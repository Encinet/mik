use super::{Connection, Lease, Registration, Sessions, State, WebChat, identity::Manifest};
use crate::domains::chat::{history::next_order, now, web::application::error};
use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD as BASE64};
use mik_protocol::wire::ChatPlayer;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use sha2::{Digest, Sha384};
use std::{
    collections::{HashMap, HashSet},
    sync::Arc,
};
use tokio::sync::mpsc;
use uuid::Uuid;

type Failure = &'static str;
pub(in crate::domains::chat::web) struct Packet {
    pub(in crate::domains::chat::web) peer: String,
    pub(in crate::domains::chat::web) frame: Value,
}

pub(super) struct Endpoint {
    pub(super) id: String,
    device: String,
    watched: HashSet<String>,
    accepted: HashMap<String, Accepted>,
}

#[derive(Deserialize)]
#[serde(tag = "type", rename_all_fields = "camelCase", deny_unknown_fields)]
enum Request {
    #[serde(rename = "privateIdentityRead")]
    ReadIdentities {
        request_id: String,
        owners: Vec<String>,
    },
    #[serde(rename = "privateIdentityPublish")]
    PublishIdentity {
        request_id: String,
        manifest: Manifest,
        reset: bool,
    },
    #[serde(rename = "privateRegister")]
    Register { endpoint: String, device: String },
    #[serde(rename = "privateUnregister")]
    Unregister { endpoint: String },
    #[serde(rename = "privateGamePrepare")]
    GamePrepare {
        request_id: String,
        target_uuid: String,
        sessions: super::game_copy::Sessions,
    },
    #[serde(rename = "privateGameSend")]
    GameSend {
        request_id: String,
        target_uuid: String,
        sessions: super::game_copy::Sessions,
        sealed: String,
    },
    #[serde(rename = "privateEndpoints")]
    Endpoints {
        request_id: String,
        target_uuid: String,
    },
    #[serde(rename = "privateSignal")]
    Signal {
        target_uuid: String,
        endpoint: String,
        signal: Signal,
    },
    #[serde(rename = "privateSend")]
    Send {
        request_id: String,
        target_uuid: String,
        sender_endpoint: String,
        sender_name: String,
        target_name: String,
        body: String,
        signature: String,
        wraps: Vec<KeyEnvelope>,
    },
}

#[derive(Deserialize, Serialize)]
#[serde(
    tag = "kind",
    rename_all = "camelCase",
    rename_all_fields = "camelCase",
    deny_unknown_fields
)]
enum Signal {
    Start,
    Hello {
        generation: u64,
        nonce: String,
        key: String,
        signature: String,
    },
    Reply {
        generation: u64,
        nonce: String,
        key: String,
        signature: String,
    },
    Kem {
        generation: u64,
        ciphertext: String,
    },
    Confirm {
        generation: u64,
        mac: String,
    },
    Receipt {
        request_id: String,
        session: String,
        sequence: u8,
        digest: String,
        mac: String,
    },
}

impl Signal {
    fn valid(&self) -> bool {
        let valid_generation = |value: u64| (1..=9_007_199_254_740_991).contains(&value);
        match self {
            Self::Start => true,
            Self::Hello {
                generation,
                nonce,
                key,
                signature,
            }
            | Self::Reply {
                generation,
                nonce,
                key,
                signature,
            } => {
                valid_generation(*generation)
                    && encoded(nonce, 32)
                    && encoded(key, 1568)
                    && encoded(signature, 4627)
            }
            Self::Kem {
                generation,
                ciphertext,
            } => valid_generation(*generation) && encoded(ciphertext, 1568),
            Self::Confirm { generation, mac } => valid_generation(*generation) && encoded(mac, 48),
            Self::Receipt {
                request_id,
                session,
                sequence,
                digest,
                mac,
            } => {
                uuid(request_id)
                    && *sequence < 64
                    && [session, digest, mac].iter().all(|v| encoded(v, 48))
            }
        }
    }
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
struct KeyEnvelope {
    player_uuid: String,
    endpoint: String,
    session: String,
    sequence: u8,
    wrap: String,
}

struct Message {
    sender_endpoint: String,
    sender_name: String,
    target_name: String,
    body: String,
    signature: String,
    wraps: Vec<KeyEnvelope>,
}

struct Route {
    sender: ChatPlayer,
    target: ChatPlayer,
    game: bool,
}

pub(super) fn uuid(s: &str) -> bool {
    Uuid::try_parse(s).is_ok_and(|id| id.to_string() == s)
}

fn encoded(s: &str, bytes: usize) -> bool {
    s.len() == (bytes * 4).div_ceil(3) && BASE64.decode(s).is_ok_and(|v| v.len() == bytes)
}

struct Accepted {
    digest: [u8; 48],
    created: i64,
    order: String,
}

impl Accepted {
    fn response(&self, owner: &str, id: &str) -> Value {
        json!({
            "type":"accepted","requestId":id,"messageId":format!("private:{owner}:{id}"),
            "createdAt":self.created,"order":self.order,
        })
    }
}

type Delivery = (mpsc::OwnedPermit<Packet>, Packet);

impl WebChat {
    pub(in crate::domains::chat::web) fn open_private(
        &self,
        registration: &Registration<'_>,
    ) -> Option<mpsc::Receiver<Packet>> {
        let (tx, rx) = mpsc::channel(16);
        self.lock_sessions()?
            .connections
            .get_mut(&registration.id)?
            .private_output = Some(tx);
        Some(rx)
    }

    pub(in crate::domains::chat::web) async fn private_request(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        input: &[u8],
    ) -> Option<Value> {
        let request = serde_json::from_slice(input).ok()?;
        if !session.state.borrow().permits_reply(lease, now()) {
            return Some(error("", "authorization_expired"));
        }
        let reply = match request {
            Request::ReadIdentities { request_id, owners } => self
                .read_identities(&request_id, owners)
                .await
                .unwrap_or_else(|why| error(&request_id, why)),
            Request::PublishIdentity { request_id, manifest, reset } => self
                .publish_identity(session, lease, &request_id, manifest, reset)
                .await
                .unwrap_or_else(|why| error(&request_id, why)),
            Request::Register { endpoint, device } => self
                .register_private(session, lease, endpoint, device)
                .await
                .unwrap_or_else(|why| error("", why)),
            Request::Unregister { endpoint } => self
                .unregister_private(session, lease, &endpoint)
                .unwrap_or_else(|why| error("", why)),
            Request::GamePrepare { request_id, target_uuid, sessions } => {
                self.game_copy(session, lease, &request_id, &target_uuid, sessions, None).await
            }
            Request::GameSend { request_id, target_uuid, sessions, sealed } => {
                self.game_copy(session, lease, &request_id, &target_uuid, sessions, Some(sealed)).await
            }
            Request::Endpoints { request_id, target_uuid } => self
                .private_directory(session, lease, &request_id, &target_uuid)
                .unwrap_or_else(|why| error(&request_id, why)),
            Request::Signal { target_uuid, endpoint, signal } => self
                .private_signal(session, lease, &target_uuid, &endpoint, &signal)
                .unwrap_or_else(|why| json!({
                    "type":"privateSignalRejected","endpoint":endpoint,"signal":signal,"error":why
                })),
            Request::Send { request_id, target_uuid, sender_endpoint, sender_name, target_name, body, signature, wraps } => self
                .route_private(session, lease, &request_id, &target_uuid, Message {
                    sender_endpoint, sender_name, target_name, body, signature, wraps,
                })
                .unwrap_or_else(|why| error(&request_id, why)),
        };
        Some(reply)
    }

    fn private_directory(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        id: &str,
        target: &str,
    ) -> Result<Value, Failure> {
        let owner = &lease.grant.player_uuid;
        if !uuid(id) || owner == target {
            return Err("invalid_request");
        }
        if !self.allow_read(owner) {
            return Err("chat_busy");
        }
        Route::resolve(self, lease, target)?;
        let mut sessions = self.lock_sessions().ok_or("chat_busy")?;
        if !session.state.borrow().permits_reply(lease, now()) {
            return Err("authorization_expired");
        }
        sessions.watch_private(&session.id, target)?;
        let at = now();
        let targets = sessions.active_web(target, at);
        if targets.is_empty() {
            return Err("private_web_offline");
        }
        let endpoints: Vec<_> = targets
            .into_iter()
            .chain(sessions.active_web(owner, at))
            .filter_map(|(connection, authority)| connection.endpoint(&authority))
            .collect();
        Ok(
            json!({"type":"privateEndpoints","targetUuid":target,"requestId":id,"endpoints":endpoints}),
        )
    }

    fn unregister_private(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        endpoint: &str,
    ) -> Result<Value, Failure> {
        let mut sessions = self.lock_sessions().ok_or("chat_busy")?;
        let connection = sessions
            .connections
            .get_mut(&session.id)
            .ok_or("authorization_expired")?;
        if !encoded(endpoint, 32)
            || !connection.state.borrow().permits_reply(lease, now())
            || connection
                .private
                .as_ref()
                .is_some_and(|current| current.id != endpoint)
        {
            return Err("invalid_endpoint");
        }
        if connection.private.take().is_some() {
            sessions.private_changed(&lease.grant.player_uuid, Some(endpoint));
        }
        Ok(json!({"type":"privateUnregistered"}))
    }

    fn private_signal(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        target: &str,
        endpoint: &str,
        signal: &Signal,
    ) -> Result<Value, Failure> {
        if !encoded(endpoint, 32) || !signal.valid() {
            return Err("invalid_request");
        }
        let route = Route::resolve(self, lease, target)?;
        let mut sessions = self.lock_sessions().ok_or("chat_busy")?;
        let at = now();
        let source = sessions.source(session, lease, at)?;
        if source["endpoint"] == endpoint {
            return Err("invalid_endpoint");
        }
        sessions.watch_private(&session.id, target)?;
        let output = sessions.private_output(target, endpoint, at)?;
        output
            .try_send(Packet {
                peer: route.sender.id,
                frame: json!({"type":"privateSignal","source":source,"signal":signal}),
            })
            .map_err(|_| "private_peer_busy")?;
        Ok(json!({"type":"privateSignalQueued"}))
    }

    fn route_private(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        id: &str,
        target: &str,
        message: Message,
    ) -> Result<Value, Failure> {
        let owner = &lease.grant.player_uuid;
        if !uuid(id) || owner == target {
            return Err("invalid_request");
        }
        let route = Route::resolve(self, lease, target)?;
        let mut sessions = self.lock_sessions().ok_or("chat_busy")?;
        let at = now();
        let source = sessions.source(session, lease, at)?;
        if source["endpoint"] != message.sender_endpoint {
            return Err("private_endpoints_changed");
        }
        let digest = message.digest(target)?;
        let endpoint = sessions
            .connections
            .get(&session.id)
            .and_then(|c| c.private.as_ref())
            .ok_or("private_local_preparing")?;
        if let Some(old) = endpoint.accepted.get(id) {
            return if old.digest == digest {
                Ok(old.response(owner, id))
            } else {
                Err("private_request_conflict")
            };
        }
        if message.sender_name != route.sender.name || message.target_name != route.target.name {
            return Err("private_endpoints_changed");
        }
        let committed = Accepted {
            digest,
            created: at,
            order: next_order(None, at).map_err(|_| "chat_busy")?,
        };
        let batch = message.prepare(&sessions, &route, id, &source, &committed)?;
        if !self.chat.allow_web_send(owner) {
            return Err("rate_limited");
        }
        let endpoint = sessions
            .connections
            .get_mut(&session.id)
            .and_then(|c| c.private.as_mut())
            .ok_or("private_local_preparing")?;
        let reply = committed.response(owner, id);
        endpoint.accepted.insert(id.to_owned(), committed);
        for (permit, packet) in batch {
            permit.send(packet);
        }
        drop(sessions);
        if route.game {
            drop(self.chat.private_notice(route.sender, route.target, id));
        }
        Ok(reply)
    }
}

impl Route {
    fn resolve(web: &WebChat, lease: &Lease, target: &str) -> Result<Self, Failure> {
        if !uuid(target) {
            return Err("invalid_request");
        }
        let owner = &lease.grant.player_uuid;
        let sender = ChatPlayer {
            id: owner.clone(),
            name: lease.grant.player_name.clone(),
        };
        if owner == target {
            return Ok(Self {
                target: sender.clone(),
                sender,
                game: false,
            });
        }
        let game = web.chat.game().ok_or("recipient_unavailable")?;
        let roster = web.web_roster();
        let peer = game
            .player(owner, target, &roster.players)
            .filter(|_| !game.hidden_player(target, owner))
            .ok_or("recipient_unavailable")?;
        Ok(Self {
            sender,
            target: peer.clone(),
            game: [owner.as_str(), target]
                .iter()
                .any(|p| game.peer(p).is_some_and(|r| r.eligible)),
        })
    }
}

impl Connection {
    fn endpoint(&self, lease: &Lease) -> Option<Value> {
        let endpoint = self.private.as_ref()?;
        Some(json!({
            "playerUuid":lease.grant.player_uuid, "playerName":lease.grant.player_name,
            "endpoint":endpoint.id, "device":endpoint.device,
        }))
    }
}

impl Sessions {
    pub(super) fn register_private(
        &mut self,
        socket: &str,
        lease: &Arc<Lease>,
        endpoint: String,
        device: String,
    ) -> Result<Value, Failure> {
        if self.connections.values().any(|connection| {
            connection
                .private
                .as_ref()
                .is_some_and(|entry| entry.id == endpoint)
        }) {
            return Err("invalid_endpoint");
        }
        let connection = self
            .connections
            .get_mut(socket)
            .ok_or("authorization_expired")?;
        if !connection.state.borrow().permits_reply(lease, now()) {
            return Err("authorization_expired");
        }
        if connection.private.is_some() {
            return Err("invalid_endpoint");
        }
        let ready = json!({"type":"privateReady","endpoint":endpoint});
        connection.private = Some(Endpoint {
            id: endpoint,
            device,
            watched: HashSet::new(),
            accepted: HashMap::new(),
        });
        self.private_changed(&lease.grant.player_uuid, None);
        Ok(ready)
    }

    fn watch_private(&mut self, socket: &str, target: &str) -> Result<(), Failure> {
        let source = self
            .connections
            .get_mut(socket)
            .and_then(|connection| connection.private.as_mut())
            .ok_or("private_local_preparing")?;
        if source.watched.len() >= super::MAX_CONNECTIONS && !source.watched.contains(target) {
            source.watched.clear();
        }
        source.watched.insert(target.to_owned());
        Ok(())
    }

    fn active_web(&self, owner: &str, at: i64) -> Vec<(&Connection, Arc<Lease>)> {
        self.confirmed_by_player
            .get(owner)
            .into_iter()
            .flatten()
            .filter_map(|id| self.connections.get(id))
            .filter_map(|connection| {
                let State::Authorized(lease) = &*connection.state.borrow() else {
                    return None;
                };
                (lease.grant.expires_at > at).then(|| (connection, lease.clone()))
            })
            .collect()
    }

    fn source(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        at: i64,
    ) -> Result<Value, Failure> {
        if !session.state.borrow().permits_reply(lease, at) {
            return Err("authorization_expired");
        }
        self.connections
            .get(&session.id)
            .and_then(|c| c.endpoint(lease))
            .ok_or("private_local_preparing")
    }

    fn private_output(
        &self,
        owner: &str,
        endpoint: &str,
        at: i64,
    ) -> Result<&mpsc::Sender<Packet>, Failure> {
        self.active_web(owner, at)
            .into_iter()
            .find_map(|(connection, _)| {
                let participant = connection.private.as_ref()?;
                (participant.id == endpoint)
                    .then_some(connection.private_output.as_ref())
                    .flatten()
            })
            .ok_or("private_endpoints_changed")
    }

    pub(super) fn private_changed(&self, owner: &str, removed: Option<&str>) {
        self.notify_private(
            owner,
            &json!({"type":"privateEndpointsChanged","playerUuid":owner,"removed":removed}),
        );
    }

    pub(super) fn identity_committed(&mut self, owner: &str, approved: &[String], reset: bool) {
        let mut removed = Vec::new();
        if let Some(sockets) = self.confirmed_by_player.get(owner) {
            for socket in sockets {
                if let Some(connection) = self.connections.get_mut(socket)
                    && connection
                        .private
                        .as_ref()
                        .is_some_and(|endpoint| reset || !approved.contains(&endpoint.device))
                    && let Some(endpoint) = connection.private.take()
                {
                    removed.push(endpoint.id);
                }
            }
        }
        for endpoint in removed {
            self.private_changed(owner, Some(&endpoint));
        }
        self.notify_private(
            owner,
            &json!({"type":"privateIdentityChanged","playerUuid":owner}),
        );
    }

    fn notify_private(&self, owner: &str, frame: &Value) {
        for connection in self.connections.values() {
            let State::Authorized(lease) = &*connection.state.borrow() else {
                continue;
            };
            if (lease.grant.player_uuid == owner
                || connection
                    .private
                    .as_ref()
                    .is_some_and(|endpoint| endpoint.watched.contains(owner)))
                && let Some(output) = &connection.private_output
            {
                drop(output.try_send(Packet {
                    peer: owner.to_owned(),
                    frame: frame.clone(),
                }));
            }
        }
    }
}

impl Message {
    fn digest(&self, target: &str) -> Result<[u8; 48], Failure> {
        let input = serde_json::to_vec(&(
            target,
            &self.sender_endpoint,
            &self.sender_name,
            &self.target_name,
            &self.body,
            &self.signature,
            &self.wraps,
        ))
        .map_err(|_| "invalid_request")?;
        Ok(Sha384::digest(input).into())
    }

    fn prepare(
        self,
        sessions: &Sessions,
        route: &Route,
        id: &str,
        source: &Value,
        committed: &Accepted,
    ) -> Result<Vec<Delivery>, Failure> {
        if !encoded(&self.signature, 4627)
            || !(39..=1403).contains(&self.body.len())
            || BASE64.decode(&self.body).is_err()
            || self.wraps.is_empty()
            || self.wraps.len() >= 2 * super::MAX_PER_PLAYER
        {
            return Err("invalid_request");
        }
        let mut seen = HashSet::new();
        let mut manifest = Vec::new();
        let mut outputs = Vec::new();
        let mut has_target = false;
        for wrap in self.wraps {
            if (wrap.player_uuid != route.target.id && wrap.player_uuid != route.sender.id)
                || !encoded(&wrap.endpoint, 32)
                || source["endpoint"] == wrap.endpoint
                || !seen.insert(wrap.endpoint.clone())
                || !encoded(&wrap.session, 48)
                || wrap.sequence >= 64
                || !encoded(&wrap.wrap, 48)
            {
                return Err("invalid_request");
            }
            has_target |= wrap.player_uuid == route.target.id;
            let bytes = BASE64.decode(&wrap.wrap).map_err(|_| "invalid_request")?;
            manifest.push(json!({
                "playerUuid":wrap.player_uuid, "endpoint":wrap.endpoint, "session":wrap.session,
                "sequence":wrap.sequence, "digest":BASE64.encode(Sha384::digest(bytes)),
            }));
            let permit = sessions
                .private_output(&wrap.player_uuid, &wrap.endpoint, committed.created)?
                .clone()
                .try_reserve_owned()
                .map_err(|_| "private_peer_busy")?;
            let peer = if wrap.player_uuid == route.target.id {
                &route.sender.id
            } else {
                &route.target.id
            };
            outputs.push((permit, peer.clone(), wrap.wrap));
        }
        if !has_target {
            return Err("private_peer_preparing");
        }
        Ok(outputs.into_iter().map(|(permit, peer, wrap)| (permit, Packet {
            peer,
            frame: json!({
                "type":"privateMessage","requestId":id,"sender":source,
                "targetUuid":route.target.id,"targetName":route.target.name,
                "body":self.body,"signature":self.signature,"manifest":manifest,"wrap":wrap,
                "createdAt":committed.created,"order":committed.order,
            }),
        })).collect())
    }
}

#[cfg(test)]
mod tests {
    use super::super::identity::tests::{device, signed};
    use super::*;
    use crate::domains::chat::web::test_support::{grant, open_chat};
    use mik_protocol::wire::AccountPolicy;
    use std::net::Ipv4Addr;

    fn login<'a>(web: &'a WebChat, player: &str) -> (Registration<'a>, Arc<Lease>) {
        login_at(web, player, now() - 1_000)
    }

    fn login_at<'a>(
        web: &'a WebChat,
        player: &str,
        authenticated_at: i64,
    ) -> (Registration<'a>, Arc<Lease>) {
        let login = Uuid::new_v4().to_string();
        let socket = web.register(Ipv4Addr::LOCALHOST.into(), &login).unwrap();
        let mut authority = grant(&socket, &login, now());
        authority.player_uuid = player.to_owned();
        authority.authenticated_at = authenticated_at;
        web.authorize(authority, &AccountPolicy::default(), false, now());
        web.confirm(&socket.id);
        let State::Authorized(lease) = socket.state.borrow().clone() else {
            panic!("lease required");
        };
        (socket, lease)
    }

    async fn call(socket: &Registration<'_>, lease: &Arc<Lease>, frame: &Value) -> Value {
        socket
            .owner
            .private_request(socket, lease, &serde_json::to_vec(frame).unwrap())
            .await
            .unwrap()
    }

    async fn register(
        socket: &Registration<'_>,
        lease: &Arc<Lease>,
        byte: u8,
    ) -> (String, mpsc::Receiver<Packet>) {
        let endpoint = BASE64.encode([byte; 32]);
        let mut output = socket.owner.open_private(socket).unwrap();
        let result = call(
            socket,
            lease,
            &json!({
                "type":"privateRegister","endpoint":endpoint,"device":device(byte),
            }),
        )
        .await;
        assert_eq!(result["type"], "privateReady");
        assert_eq!(
            output.try_recv().unwrap().frame["type"],
            "privateEndpointsChanged"
        );
        (endpoint, output)
    }

    fn drain(output: &mut mpsc::Receiver<Packet>) {
        while output.try_recv().is_ok() {}
    }

    fn publish(owner: &str, version: u64, root: u8, devices: &[u8], reset: bool) -> Value {
        json!({
            "type":"privateIdentityPublish", "requestId":Uuid::new_v4(),
            "manifest":signed(owner, version, root, devices), "reset":reset
        })
    }

    async fn expect_published(socket: &Registration<'_>, lease: &Arc<Lease>, frame: Value) {
        assert_eq!(
            call(socket, lease, &frame).await["type"],
            "privateIdentityPublished"
        );
    }

    #[tokio::test]
    async fn atomic_private_fanout_and_ephemeral_idempotence() {
        let (_dir, web) = open_chat().await;
        web.chat.project_game(Some(Vec::new()));
        let owner = Uuid::new_v4().to_string();
        let peer = Uuid::new_v4().to_string();
        let (alice, a) = login(&web, &owner);
        let (bob, b) = login(&web, &peer);
        let (sibling, c) = login(&web, &peer);
        expect_published(&alice, &a, publish(&owner, 1, 9, &[1], false)).await;
        expect_published(&bob, &b, publish(&peer, 1, 8, &[2], false)).await;
        expect_published(&bob, &b, publish(&peer, 2, 8, &[2, 3], false)).await;
        let (sender, mut out_a) = register(&alice, &a, 1).await;
        let (first, mut out_b) = register(&bob, &b, 2).await;
        let (second, mut out_c) = register(&sibling, &c, 3).await;
        let id = Uuid::new_v4().to_string();
        let lookup = json!({"type":"privateEndpoints","requestId":id,"targetUuid":peer});
        let directory = call(&alice, &a, &lookup).await;
        assert_eq!(directory["endpoints"].as_array().unwrap().len(), 3);
        drain(&mut out_b);
        let wrap = |endpoint: &str| {
            json!({
                "playerUuid":peer,"endpoint":endpoint,"session":BASE64.encode([4;48]),
                "sequence":0,"wrap":BASE64.encode([5;48]),
            })
        };
        let envelope = json!({
            "type":"privateSend","requestId":id,"targetUuid":peer,"senderEndpoint":sender,
            "senderName":a.grant.player_name,"targetName":b.grant.player_name,
            "signature":BASE64.encode([6;4627]),"body":BASE64.encode([7;29]),
            "wraps":[wrap(&first),wrap(&second)],
        });
        let full = {
            let sessions = web.lock_sessions().unwrap();
            sessions.connections[&sibling.id]
                .private_output
                .clone()
                .unwrap()
        };
        while full
            .try_send(Packet {
                peer: peer.clone(),
                frame: Value::Null,
            })
            .is_ok()
        {}
        assert_eq!(
            call(&alice, &a, &envelope).await["error"],
            "private_peer_busy"
        );
        assert!(
            out_b.try_recv().is_err(),
            "no peer gets a partially admitted batch"
        );
        drain(&mut out_c);
        let accepted = call(&alice, &a, &envelope).await;
        assert_eq!(accepted["type"], "accepted");
        for output in [&mut out_b, &mut out_c] {
            let delivered = output.try_recv().unwrap().frame;
            assert_eq!(delivered["type"], "privateMessage");
            assert_eq!(delivered["order"], accepted["order"]);
            assert_eq!(delivered["manifest"].as_array().unwrap().len(), 2);
        }
        assert!(
            out_a.try_recv().is_err(),
            "originating endpoint echoes locally"
        );
        assert_eq!(call(&alice, &a, &envelope).await, accepted);
        assert!(out_b.try_recv().is_err());
        let mut changed = envelope;
        changed["body"] = json!(BASE64.encode([8; 29]));
        assert_eq!(
            call(&alice, &a, &changed).await["error"],
            "private_request_conflict"
        );
        expect_published(&bob, &b, publish(&peer, 3, 8, &[2], false)).await;
        assert_eq!(out_a.try_recv().unwrap().frame["removed"], second);
        assert_eq!(
            out_b.try_recv().unwrap().frame["type"],
            "privateEndpointsChanged"
        );
        assert_eq!(
            out_a.try_recv().unwrap().frame["type"],
            "privateIdentityChanged"
        );
        assert_eq!(
            call(&alice, &a, &lookup).await["endpoints"]
                .as_array()
                .unwrap()
                .len(),
            2
        );
        let revoked = json!({"type":"privateRegister","endpoint":second,"device":device(3)});
        assert_eq!(
            call(&sibling, &c, &revoked).await["error"],
            "private_device_unapproved"
        );
    }

    #[tokio::test]
    async fn identity_updates_use_the_authenticated_owner_and_a_single_current_version() {
        let (_dir, web) = open_chat().await;
        let owner = Uuid::new_v4().to_string();
        let stranger = Uuid::new_v4().to_string();
        let (old, old_lease) = login_at(&web, &owner, now() - 301_000);
        let (fresh, fresh_lease) = login(&web, &owner);
        let foreign = publish(&stranger, 1, 5, &[1], false);
        assert_eq!(
            call(&old, &old_lease, &foreign).await["error"],
            "private_identity_invalid"
        );
        assert_eq!(
            call(&old, &old_lease, &publish(&owner, 1, 5, &[1], false)).await["type"],
            "privateIdentityPublished"
        );
        let change = publish(&owner, 2, 5, &[1, 2], false);
        let other = publish(&owner, 2, 5, &[1, 3], false);
        let (one, two) = tokio::join!(
            call(&old, &old_lease, &change),
            call(&fresh, &fresh_lease, &other)
        );
        let mut replies = [one["type"].as_str().unwrap(), two["type"].as_str().unwrap()];
        replies.sort_unstable();
        assert_eq!(replies, ["error", "privateIdentityPublished"]);
        assert_eq!(
            if one["type"] == "error" {
                one["error"].clone()
            } else {
                two["error"].clone()
            },
            "private_identity_conflict"
        );

        let reset = publish(&owner, 3, 7, &[2], true);
        assert_eq!(
            call(&old, &old_lease, &reset).await["error"],
            "reauthentication_required"
        );
        assert_eq!(
            call(&fresh, &fresh_lease, &reset).await["type"],
            "privateIdentityPublished"
        );
        let request_id = Uuid::new_v4().to_string();
        let read = call(
            &old,
            &old_lease,
            &json!({
                "type":"privateIdentityRead", "requestId":request_id, "owners":[owner, stranger],
            }),
        )
        .await;
        assert_eq!(read["requestId"], request_id);
        assert_eq!(read["entries"][0]["manifest"], reset["manifest"]);
        assert!(read["entries"][1]["manifest"].is_null());
    }
}
