use super::{ChatService, require_readable_recipient};
use crate::domains::chat::{
    HistoryError, body,
    history::{Admission, Append},
    mentions,
    model::{
        Destination, MAX_BODY_PARTS, destination, external_account, mentioned_person,
        normalize_visibility, player_principal, room, validate_player,
    },
};
use mik_protocol::wire::{
    ChatDestination, ChatEvent, ChatPublication, ChatRecord, ChatResolution, ChatResolved,
    ChatUserRecord, PaperChatDelivery,
    chat_destination::Target,
    chat_publication::{Subject, post},
    chat_record::Kind,
};
use prost::Message;
use sha2::{Digest, Sha256};
use std::collections::BTreeSet;

impl ChatService {
    pub(crate) fn paper_delivery(&self, event: ChatEvent) -> PaperChatDelivery {
        let body = match event
            .record
            .as_ref()
            .and_then(|record| record.kind.as_ref())
        {
            Some(Kind::User(user)) => user.body.as_ref(),
            _ => None,
        };
        let mut players = BTreeSet::new();
        if let Some(body) = body {
            for part in &body.parts {
                if let Some(person) = part.content.as_ref().and_then(mentioned_person)
                    && let Some(player) = self.current_mention_player(person)
                {
                    players.insert(player);
                }
            }
        }
        PaperChatDelivery {
            event: Some(event),
            mention_player_ids: players.into_iter().map(|id| id.to_string()).collect(),
        }
    }

    /// Read-only: no history, relay, receipt, or notification is produced by a preview.
    pub(crate) fn resolve_paper(
        &self,
        mut request: ChatResolution,
    ) -> Result<ChatResolved, HistoryError> {
        let author = request
            .author
            .ok_or(HistoryError::Invalid("missing chat author"))?;
        validate_player(&author)?;
        normalize_visibility(request.visibility_limit.as_mut())?;
        if request.groups.len() > MAX_BODY_PARTS {
            return Err(HistoryError::Invalid("invalid chat body size"));
        }
        let record = ChatRecord {
            platform: "game".into(),
            kind: Some(Kind::User(ChatUserRecord {
                author: Some(player_principal(author)),
                destination: request.destination,
                body: None,
            })),
            ..Default::default()
        };
        if let Destination::Private { recipient, .. } = destination(&record)? {
            validate_player(recipient)?;
        }
        let mut entry = ChatEvent {
            record: Some(record),
            visibility: request.visibility_limit,
            ..Default::default()
        };
        let game = self.game();
        if let Some(game) = &game {
            game.restrict(&mut entry);
        }
        let roster = self.web_roster();
        let lookup =
            mentions::Lookup::new(&entry, game.as_deref(), &roster.players, self.bindings());
        Ok(ChatResolved {
            groups: body::resolve_groups(request.groups, lookup, request.allow_broadcast)?,
        })
    }

    pub(crate) async fn publish_paper(
        &self,
        mut publication: ChatPublication,
    ) -> Result<String, HistoryError> {
        normalize_visibility(publication.visibility_limit.as_mut())?;
        // The fingerprint covers the submission, not the current roster or bindings.
        let digest: [u8; 32] = Sha256::digest(publication.encode_to_vec()).into();
        let PaperSubmission {
            mut entry,
            requires_remote,
        } = paper_submission(publication)?;
        if !requires_remote && let Some(game) = self.game() {
            game.restrict(&mut entry);
        }
        if requires_remote {
            let Some(record) = entry.record.as_ref() else {
                return Err(HistoryError::Invalid("missing record"));
            };
            let Destination::Private { author, .. } = destination(record)? else {
                return Err(HistoryError::Invalid("private destination required"));
            };
            if let Some(id) = self.private_receipt(
                &format!("game:{}:{}", author.id, entry.message_id),
                &hex::encode(digest),
            )? {
                return Ok(id);
            }
            let view = self.game().ok_or(HistoryError::Busy)?;
            view.restrict(&mut entry);
            let Some(record) = &entry.record else {
                return Err(HistoryError::Invalid("message record required"));
            };
            let Destination::Private { author, recipient } = destination(record)? else {
                return Err(HistoryError::Invalid(
                    "remote delivery requires a direct post",
                ));
            };
            let roster = self.web_roster();
            if view
                .web_player(&author.id, &recipient.id, &roster.players)
                .is_none()
            {
                return Err(HistoryError::RecipientUnavailable);
            }
            require_readable_recipient(&entry)?;
        }
        if entry
            .record
            .as_ref()
            .is_some_and(|r| matches!(destination(r), Ok(Destination::Private { .. })))
        {
            return self.private_live(entry, None, &hex::encode(digest), false);
        }
        self.commit(Append {
            entry,
            admission: Admission::Paper(digest),
        })
        .await
    }
}

struct PaperSubmission {
    entry: ChatEvent,
    requires_remote: bool,
}

fn paper_submission(publication: ChatPublication) -> Result<PaperSubmission, HistoryError> {
    let mut requires_remote = false;
    let kind = match publication.subject {
        Some(Subject::Presence(notice)) => Kind::Presence(notice),
        Some(Subject::Post(post)) => {
            let destination = match post.destination {
                Some(post::Destination::Room(value)) => room(
                    mik_protocol::wire::chat_destination::Room::try_from(value)
                        .map_err(|_| HistoryError::Invalid("invalid chat room"))?,
                ),
                Some(post::Destination::Direct(direct)) => {
                    requires_remote = direct.require_remote_recipient;
                    ChatDestination {
                        target: direct.recipient.map(Target::Recipient),
                    }
                }
                None => return Err(HistoryError::Invalid("chat destination required")),
            };
            let body = post
                .body
                .ok_or(HistoryError::Invalid("missing resolved body"))?;
            if body.parts.iter().any(|part| {
                part.content
                    .as_ref()
                    .and_then(mentioned_person)
                    .and_then(external_account)
                    .is_some()
            }) {
                return Err(HistoryError::Invalid(
                    "Paper cannot assert external mention identities",
                ));
            }
            Kind::User(ChatUserRecord {
                destination: Some(destination),
                author: post.author.map(player_principal),
                body: Some(body),
            })
        }
        None => return Err(HistoryError::Invalid("Paper publication subject required")),
    };
    Ok(PaperSubmission {
        entry: ChatEvent {
            game_sessions: None,
            message_id: publication.message_id,
            record: Some(ChatRecord {
                platform: "game".into(),
                created_at_ms: publication.created_at_ms,
                kind: Some(kind),
            }),
            visibility: publication.visibility_limit,
        },
        requires_remote,
    })
}
