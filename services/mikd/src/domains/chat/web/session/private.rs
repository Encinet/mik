use super::{Lease, Registration, Sessions, State, WebChat};
use crate::domains::chat::{history::next_order, now, web::application::error};
use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD as BASE64};
use mik_protocol::wire::ChatPlayer;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use sha2::{Digest, Sha384};
use std::{collections::HashMap, sync::Arc};
use tokio::sync::mpsc;
use uuid::Uuid;

type Failure = &'static str;
pub(in crate::domains::chat::web) struct Packet {
    pub(in crate::domains::chat::web) peer: String,
    pub(in crate::domains::chat::web) frame: Value,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Identity {
    player_uuid: String,
    player_name: String,
    key: String,
    #[serde(skip)]
    fingerprint: String,
}

#[derive(Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
struct Prekey {
    generation: u32,
    key: String,
    until: i64,
    signature: String,
}

pub(super) struct Endpoint {
    identity: Identity,
    prekey: Option<(String, Prekey)>,
    generation: u32,
}

#[derive(Deserialize)]
#[serde(tag = "type", rename_all_fields = "camelCase", deny_unknown_fields)]
enum Request {
    #[serde(rename = "privateRegister")]
    Register { key: String, prekey: Prekey },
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
    #[serde(rename = "privatePrekey")]
    Publish { prekey: Prekey },
    #[serde(rename = "privateEndpoints")]
    Directory {
        request_id: String,
        target_uuid: String,
    },
    #[serde(rename = "privateSend")]
    Send {
        request_id: String,
        target_uuid: String,
        body: String,
        signature: String,
        wraps: Vec<Envelope>,
    },
}
#[derive(Deserialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
struct Envelope {
    fingerprint: String,
    key_id: String,
    wrap: String,
}
struct Message {
    body: String,
    signature: String,
    wraps: Vec<Envelope>,
}
struct Route<'a> {
    id: &'a str,
    sender: ChatPlayer,
    target: ChatPlayer,
    game: bool,
}
struct Participant<'a> {
    socket: String,
    endpoint: &'a Endpoint,
    key_id: &'a str,
    prekey: &'a Prekey,
    output: &'a mpsc::Sender<Packet>,
}

fn encoded(s: &str, bytes: usize) -> bool {
    s.len() == (bytes * 4).div_ceil(3)
        && s.bytes()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, b'-' | b'_'))
}
fn fingerprint(value: &str, bytes: usize) -> Result<String, Failure> {
    if !encoded(value, bytes) {
        return Err("invalid_endpoint");
    }
    Ok(BASE64.encode(Sha384::digest(
        BASE64.decode(value).map_err(|_| "invalid_endpoint")?,
    )))
}

impl Endpoint {
    fn publish(&mut self, prekey: Prekey) -> Result<Value, Failure> {
        if prekey.generation > self.generation {
            let at = now();
            if prekey.until <= at
                || prekey.until > at + 130_000
                || !encoded(&prekey.signature, 4627)
            {
                return Err("invalid_endpoint");
            }
            let id = fingerprint(&prekey.key, 1568)?;
            self.generation = prekey.generation;
            self.prekey = Some((id, prekey));
        }
        Ok(json!({"type":"privateKeyPublished"}))
    }
}

impl WebChat {
    pub(in crate::domains::chat::web) fn open_private(
        &self,
        registration: &Registration<'_>,
    ) -> Option<mpsc::Receiver<Packet>> {
        let (tx, rx) = mpsc::channel(8);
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
        let (id, target, message) = match request {
            Request::Register { key, prekey } => {
                let mut sessions = self.lock_sessions()?;
                let connection = sessions.connections.get_mut(&session.id)?;
                if connection.private.is_some() {
                    return Some(error("", "invalid_endpoint"));
                }
                let Ok(hash) = fingerprint(&key, 2592) else {
                    return Some(error("", "invalid_endpoint"));
                };
                let mut endpoint = Endpoint {
                    identity: Identity {
                        player_uuid: lease.grant.player_uuid.clone(),
                        player_name: lease.grant.player_name.clone(),
                        key,
                        fingerprint: hash,
                    },
                    prekey: None,
                    generation: 0,
                };
                if prekey.generation != 1 {
                    return Some(error("", "invalid_endpoint"));
                }
                if let Err(why) = endpoint.publish(prekey) {
                    return Some(error("", why));
                }
                connection.private = Some(endpoint);
                return Some(json!({"type":"privateReady"}));
            }
            Request::Publish { prekey } => {
                let mut sessions = self.lock_sessions()?;
                let endpoint = sessions
                    .connections
                    .get_mut(&session.id)?
                    .private
                    .as_mut()?;
                return Some(
                    endpoint
                        .publish(prekey)
                        .unwrap_or_else(|why| error("", why)),
                );
            }
            Request::GamePrepare {
                request_id,
                target_uuid,
                sessions,
            } => {
                return Some(
                    self.game_copy(session, lease, &request_id, &target_uuid, sessions, None)
                        .await,
                );
            }
            Request::GameSend {
                request_id,
                target_uuid,
                sessions,
                sealed,
            } => {
                return Some(
                    self.game_copy(
                        session,
                        lease,
                        &request_id,
                        &target_uuid,
                        sessions,
                        Some(sealed),
                    )
                    .await,
                );
            }
            Request::Directory {
                request_id,
                target_uuid,
            } => (request_id, target_uuid, None),
            Request::Send {
                request_id,
                target_uuid,
                body,
                signature,
                wraps,
            } => (
                request_id,
                target_uuid,
                Some(Message {
                    body,
                    signature,
                    wraps,
                }),
            ),
        };
        Some(
            self.route_private(session, lease, &id, &target, message)
                .unwrap_or_else(|why| error(&id, why)),
        )
    }

    fn route_private(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        id: &str,
        target: &str,
        message: Option<Message>,
    ) -> Result<Value, Failure> {
        let owner = &lease.grant.player_uuid;
        let route = Route::resolve(self, lease, id, target)?;
        let mut sessions = self.lock_sessions().ok_or("chat_busy")?;
        let at = now();
        let mut sockets = sessions.active_sockets(owner, at);
        if !sockets.contains(&session.id) {
            return Err("authorization_expired");
        }
        let targets = sessions.active_sockets(target, at);
        if targets.is_empty() {
            return Err("private_web_offline");
        }
        sockets.extend(targets);
        let mut participants = sessions.private_participants(&sockets, at);
        if let Some(message) = &message {
            // Endpoints that became ready after lookup are eligible for the next message.
            participants.retain(|p| {
                message
                    .wraps
                    .iter()
                    .any(|w| w.fingerprint == p.endpoint.identity.fingerprint)
            });
        }
        let unavailable = if message.is_some() {
            "private_keys_changed"
        } else {
            "private_key_unverified"
        };
        let source = &participants
            .iter()
            .find(|p| p.socket == session.id)
            .ok_or(unavailable)?
            .endpoint
            .identity;
        if !participants
            .iter()
            .any(|p| p.endpoint.identity.player_uuid == target)
        {
            return Err(unavailable);
        }
        let Some(message) = message else {
            let directory = participants
                .iter()
                .map(Participant::directory_entry)
                .collect::<Vec<_>>();
            return Ok(
                json!({"type":"privateEndpoints","targetUuid":target,"requestId":id,"endpoints":directory}),
            );
        };
        let batch = message.prepare(&route, source, participants)?;
        if !self.chat.allow_web_send(owner) {
            return Err("rate_limited");
        }
        if !session.state.borrow().permits_reply(lease, now()) {
            return Err("authorization_expired");
        }
        // Reserve all outputs before atomically consuming exactly the keys used for this message.
        for (socket, _, _) in &batch {
            sessions
                .connections
                .get_mut(socket)
                .and_then(|c| c.private.as_mut())
                .ok_or("private_keys_changed")?
                .prekey = None;
        }
        for (_, permit, packet) in batch {
            permit.send(packet);
        }
        drop(sessions);
        if route.game {
            drop(self.chat.private_notice(route.sender, route.target, id));
        }
        Ok(json!({"type":"accepted","requestId":id,"messageId":format!("private:{owner}:{id}")}))
    }
}

impl<'a> Route<'a> {
    fn resolve(web: &WebChat, lease: &Lease, id: &'a str, target: &str) -> Result<Self, Failure> {
        let owner = &lease.grant.player_uuid;
        if owner == target
            || [id, target]
                .iter()
                .any(|s| Uuid::try_parse(s).map_or(true, |u| u.to_string() != *s))
        {
            return Err("invalid_request");
        }
        if !web.allow_read(owner) {
            return Err("chat_busy");
        }
        let game = web.chat.game().ok_or("recipient_unavailable")?;
        let roster = web.web_roster();
        let peer = game
            .player(owner, target, &roster.players)
            .filter(|_| !game.hidden_player(target, owner))
            .ok_or("recipient_unavailable")?;
        Ok(Self {
            id,
            sender: ChatPlayer {
                id: owner.clone(),
                name: lease.grant.player_name.clone(),
            },
            target: peer.clone(),
            game: [owner.as_str(), target]
                .iter()
                .any(|p| game.peer(p).is_some_and(|r| r.eligible)),
        })
    }
}

impl Participant<'_> {
    fn directory_entry(&self) -> Value {
        let mut entry = json!(self.endpoint.identity);
        entry["prekey"] = json!(self.prekey);
        entry
    }
}

impl Sessions {
    fn active_sockets(&self, player: &str, at: i64) -> Vec<String> {
        self.confirmed_by_player.get(player).into_iter().flatten().filter(|id| {
            self.connections.get(*id).is_some_and(|c| matches!(&*c.state.borrow(), State::Authorized(l) if l.grant.expires_at > at))
        }).cloned().collect()
    }

    fn private_participants(&mut self, sockets: &[String], at: i64) -> Vec<Participant<'_>> {
        for socket in sockets {
            let Some(connection) = self.connections.get_mut(socket) else {
                continue;
            };
            let Some(endpoint) = &mut connection.private else {
                continue;
            };
            if let State::Authorized(lease) = &*connection.state.borrow() {
                endpoint
                    .identity
                    .player_name
                    .clone_from(&lease.grant.player_name);
            }
        }
        sockets
            .iter()
            .filter_map(|socket| {
                let connection = self.connections.get(socket)?;
                let endpoint = connection.private.as_ref()?;
                let output = connection.private_output.as_ref()?;
                let (key_id, prekey) = endpoint.prekey.as_ref()?;
                (prekey.until > at && output.capacity() > 0 && !output.is_closed()).then(|| {
                    Participant {
                        socket: socket.clone(),
                        endpoint,
                        key_id,
                        prekey,
                        output,
                    }
                })
            })
            .collect()
    }
}

type Delivery = (String, mpsc::OwnedPermit<Packet>, Packet);
impl Message {
    fn prepare(
        self,
        route: &Route<'_>,
        source: &Identity,
        participants: Vec<Participant<'_>>,
    ) -> Result<Vec<Delivery>, Failure> {
        if !encoded(&self.signature, 4627)
            || !(39..=1403).contains(&self.body.len())
            || BASE64.decode(&self.body).is_err()
        {
            return Err("invalid_request");
        }
        if self.wraps.len() != participants.len() || self.wraps.len() > 8 {
            return Err("private_keys_changed");
        }
        let mut wraps = self
            .wraps
            .into_iter()
            .map(|w| (w.fingerprint.clone(), w))
            .collect::<HashMap<_, _>>();
        let mut manifest = Vec::new();
        let mut outputs = Vec::new();
        for participant in participants {
            let identity = &participant.endpoint.identity;
            let wrap = wraps
                .remove(&identity.fingerprint)
                .filter(|w| w.key_id == participant.key_id)
                .ok_or("private_keys_changed")?;
            let digest = fingerprint(&wrap.wrap, 1616)?;
            manifest.push(
                json!({"fingerprint":identity.fingerprint, "keyId":wrap.key_id, "digest":digest}),
            );
            let permit = participant
                .output
                .clone()
                .try_reserve_owned()
                .map_err(|_| "chat_busy")?;
            let peer = if identity.player_uuid == route.target.id {
                &route.sender.id
            } else {
                &route.target.id
            };
            outputs.push((participant.socket, permit, peer, wrap.wrap));
        }
        let created = now();
        let order = next_order(None, created).map_err(|_| "chat_busy")?;
        Ok(outputs.into_iter().map(|(socket,permit,peer,wrap)| {
            let frame = json!({"type":"privateMessage","requestId":route.id,"targetUuid":route.target.id,"targetName":route.target.name,
                "sender":source,"body":self.body,"signature":self.signature,"wrap":wrap,"manifest":manifest,
                "order":order,"createdAt":created});
            (socket,permit,Packet {peer:peer.clone(),frame})
        }).collect())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domains::chat::web::test_support::{grant, open_chat};
    use mik_protocol::wire::AccountPolicy;
    use std::net::Ipv4Addr;

    fn login<'a>(web: &'a WebChat, player: &str) -> (Registration<'a>, Arc<Lease>) {
        let login = Uuid::new_v4().to_string();
        let socket = web.register(Ipv4Addr::LOCALHOST.into(), &login).unwrap();
        let mut authority = grant(&socket, &login, now());
        authority.player_uuid = player.to_owned();
        web.authorize(authority, &AccountPolicy::default(), false, now());
        web.confirm(&socket.id);
        let State::Authorized(lease) = socket.state.borrow().clone() else {
            panic!("lease required")
        };
        (socket, lease)
    }

    fn offer(byte: u8, generation: u32) -> Value {
        json!({"type":"privatePrekey","prekey":{"generation":generation,"key":BASE64.encode(vec![byte;1568]),
            "until":now()+60_000,"signature":BASE64.encode(vec![0;4627])}})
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
    ) -> mpsc::Receiver<Packet> {
        let output = socket.owner.open_private(socket).unwrap();
        assert_eq!(
            call(
                socket,
                lease,
                &json!({"type":"privateRegister","key":BASE64.encode(vec![byte;2592]),
                    "prekey":offer(byte, 1)["prekey"]})
            )
            .await["type"],
            "privateReady"
        );
        output
    }

    #[tokio::test]
    async fn healthy_endpoints_deliver_once_across_suspension_late_publication_and_revocation() {
        let (_dir, web) = open_chat().await;
        web.chat.project_game(Some(Vec::new()));
        let owner = Uuid::new_v4().to_string();
        let peer = Uuid::new_v4().to_string();
        let (alice, a) = login(&web, &owner);
        let mut out_a = register(&alice, &a, 1).await;
        let id = Uuid::new_v4().to_string();
        let lookup = json!({"type":"privateEndpoints","requestId":id,"targetUuid":peer});
        let directory = call(&alice, &a, &lookup).await;
        assert_eq!(directory["error"], "recipient_unavailable");
        let (bob, b) = login(&web, &peer);
        let (sibling, c) = login(&web, &peer);
        let mut out_b = register(&bob, &b, 2).await;
        let directory = call(&alice, &a, &lookup).await;
        let members = directory["endpoints"].as_array().unwrap();
        assert_eq!(members.len(), 2);
        let mut late = register(&sibling, &c, 3).await;
        let wraps: Vec<_> = members
            .iter()
            .map(|m| {
                json!({
                    "fingerprint":fingerprint(m["key"].as_str().unwrap(),2592).unwrap(),
                    "keyId":fingerprint(m["prekey"]["key"].as_str().unwrap(),1568).unwrap(),
                    "wrap":BASE64.encode(vec![4;1616])
                })
            })
            .collect();
        let packet = json!({"type":"privateSend","requestId":id,"targetUuid":peer,"wraps":wraps,
            "signature":BASE64.encode(vec![5;4627]),"body":BASE64.encode([6;29])});
        assert_eq!(call(&alice, &a, &packet).await["type"], "accepted");
        assert_eq!(out_a.try_recv().unwrap().frame["type"], "privateMessage");
        assert_eq!(out_b.try_recv().unwrap().frame["type"], "privateMessage");
        assert!(late.try_recv().is_err());
        call(&alice, &a, &offer(1, 1)).await;
        call(&bob, &b, &offer(2, 1)).await;
        assert_eq!(
            call(&alice, &a, &lookup).await["error"],
            "private_key_unverified"
        );
        assert!(out_a.try_recv().is_err());
        call(&alice, &a, &offer(4, 2)).await;
        web.revoke(vec![c.grant.session_ref.clone()]);
        assert_eq!(
            call(&alice, &a, &lookup).await["error"],
            "private_key_unverified"
        );
        assert_eq!(
            call(&sibling, &c, &offer(5, 2)).await["error"],
            "authorization_expired"
        );
        call(&bob, &b, &offer(5, 2)).await;
        assert_eq!(
            call(&alice, &a, &lookup).await["endpoints"]
                .as_array()
                .unwrap()
                .len(),
            2
        );
    }
}
