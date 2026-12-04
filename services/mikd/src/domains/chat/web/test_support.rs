use super::session::{Grant, Registration, WebChat};
use crate::domains::chat::{ChatService, HistoryStore};
use std::{fs::Permissions, os::unix::fs::PermissionsExt, sync::Arc};

pub(super) async fn open_chat() -> (tempfile::TempDir, Arc<WebChat>) {
    let directory = tempfile::Builder::new()
        .permissions(Permissions::from_mode(0o700))
        .tempdir()
        .unwrap();
    let history = HistoryStore::open(&directory.path().join("chat.db"))
        .await
        .unwrap();
    let chat = Arc::new(ChatService::new(history, None));
    let web = WebChat::open(
        chat,
        Arc::default(),
        zeroize::Zeroizing::new("fixture-control".into()),
        &directory.path().join("identities.db"),
    )
    .await
    .unwrap();
    (directory, web)
}

pub(super) fn grant(connection: &Registration<'_>, login: &str, started: i64) -> Grant {
    connection.bind(&connection.id).unwrap();
    Grant {
        player_uuid: uuid::Uuid::new_v4().to_string(),
        player_name: "Player".into(),
        session_ref: login.into(),
        renewal_key: Arc::new(zeroize::Zeroizing::new([7; 48])),
        connection_id: connection.id.clone(),
        channel_binding: connection.id.clone(),
        authenticated_at: started - 1_000,
        checked_at: started,
        expires_at: started + 60_000,
    }
}
