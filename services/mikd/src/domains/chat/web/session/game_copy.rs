use super::{Lease, Registration, WebChat};
use crate::{
    domains::chat::{
        model::Channel,
        now,
        service::WebPost,
        web::application::{error, posted},
    },
    game::{GameResult, Operation},
};
use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD as BASE64};
use mik_protocol::wire::{
    ChatGameSessions, ChatPlayer, GamePrivateQuery, GamePrivateScope, game_private_result,
};
use serde::Deserialize;
use serde_json::{Value, json};
use std::sync::Arc;
use uuid::Uuid;
use zeroize::Zeroizing;

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub(super) struct Sessions {
    sender: String,
    target: String,
}

impl WebChat {
    pub(super) async fn game_copy(
        &self,
        socket: &Registration<'_>,
        lease: &Arc<Lease>,
        id: &str,
        target: &str,
        sessions: Sessions,
        sealed: Option<String>,
    ) -> Value {
        let owner = &lease.grant.player_uuid;
        let uuid = |s: &str| Uuid::try_parse(s).is_ok_and(|u| u.to_string() == s);
        if owner == target
            || !uuid(id)
            || !uuid(target)
            || [&sessions.sender, &sessions.target]
                .iter()
                .any(|s| !s.is_empty() && !uuid(s))
        {
            return error(id, "invalid_request");
        }
        if !self.allow_read(owner) {
            return error(id, "chat_busy");
        }
        let sessions = ChatGameSessions {
            sender: sessions.sender,
            target: sessions.target,
        };
        let permitted = || {
            self.chat.game().is_some_and(|game| {
                game.matches_sessions(owner, target, &sessions)
                    && game
                        .player(owner, target, &self.web_roster().players)
                        .is_some()
                    && !game.hidden_player(target, owner)
            })
        };
        if !permitted() {
            return error(id, "private_required");
        }
        let prepare = sealed.is_none();
        let sealed = match sealed {
            Some(frame) => match BASE64.decode(frame) {
                Ok(bytes) if (29..=1052).contains(&bytes.len()) => bytes,
                _ => return error(id, "invalid_message"),
            },
            None if self.chat.allow_web_send(owner) => Vec::new(),
            None => return error(id, "rate_limited"),
        };
        let query = GamePrivateQuery {
            scope: Some(GamePrivateScope {
                connection_id: socket.id.clone(),
                request_id: id.to_owned(),
                sender_uuid: owner.clone(),
                target_uuid: target.to_owned(),
                sessions: Some(sessions.clone()),
            }),
            sealed,
        };
        let authorized = {
            let state = socket.state.clone();
            let lease = lease.clone();
            move || state.has_changed().is_ok() && state.borrow().permits_reply(&lease, now())
        };
        let result = self
            .game_bridge
            .query_guarded(Operation::GamePrivate(query), authorized.clone())
            .await;
        if !authorized() {
            return error(id, "authorization_expired");
        }
        if !permitted() {
            return error(id, "private_required");
        }
        let Some(GameResult::GamePrivate(result)) = result else {
            return error(id, "chat_busy");
        };
        match result.result {
            Some(game_private_result::Result::Key(key)) if prepare && key.len() == 32 => {
                let key = Zeroizing::new(key);
                json!({"type":"privateGameKey","requestId":id,"targetUuid":target,"key":BASE64.encode(&*key)})
            }
            Some(game_private_result::Result::Text(text)) if !prepare => {
                let text = Zeroizing::new(text);
                posted(
                    id,
                    self.chat
                        .publish_web(
                            WebPost {
                                sender: ChatPlayer {
                                    id: owner.clone(),
                                    name: lease.grant.player_name.clone(),
                                },
                                staff: lease.staff,
                                channel: Channel::Private,
                                game_sessions: Some(sessions),
                                target: Some(target),
                                text: &text,
                                request_id: id,
                            },
                            authorized,
                        )
                        .await,
                )
            }
            _ => error(id, "private_required"),
        }
    }
}
