use super::{
    WebApi,
    routes::{error, no_store},
};
use crate::domains::chat::{
    now,
    web::{Grant, Outcome},
};
use axum::{
    Json,
    body::to_bytes,
    extract::{Request, State},
    http::{StatusCode, header},
    middleware::Next,
    response::{IntoResponse, Response},
};
use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD};
use serde::{Deserialize, de::DeserializeOwned};
use serde_json::json;
use std::{sync::Arc, time::Duration};
use tokio::time::timeout;
use uuid::Uuid;

pub(super) async fn authenticate(
    State(api): State<Arc<WebApi>>,
    request: Request,
    next: Next,
) -> Response {
    let Some(chat) = &api.chat else {
        return control(Outcome::Unavailable, 0);
    };
    let mut credentials = request.headers().get_all(header::AUTHORIZATION).iter();
    let token = credentials
        .next()
        .and_then(|value| value.as_bytes().strip_prefix(b"Bearer "));
    if credentials.next().is_some() || !token.is_some_and(|token| chat.authenticates_control(token))
    {
        return error(StatusCode::UNAUTHORIZED, "unauthorized");
    }
    next.run(request).await
}

fn valid_grant(grant: &Grant, now: i64) -> bool {
    Uuid::parse_str(&grant.player_uuid).is_ok_and(|id| id.to_string() == grant.player_uuid)
        && base64_token(&grant.session_ref, 43)
        && base64_token(&grant.connection_id, 43)
        && !grant.player_name.trim().is_empty()
        && grant.player_name.encode_utf16().count() <= 64
        && !grant.player_name.chars().any(char::is_control)
        && (now - 60_000..=now + 5_000).contains(&grant.checked_at)
        && (now + 1..=grant.checked_at + 60_000).contains(&grant.expires_at)
        && (1..=grant.checked_at + 5_000).contains(&grant.authenticated_at)
        && base64_token(&grant.channel_binding, 64)
}

fn base64_token(value: &str, length: usize) -> bool {
    value.len() == length && URL_SAFE_NO_PAD.decode_slice(value, &mut [0; 48]).is_ok()
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct AdmissionRequest {
    session_ref: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct BindingRequest {
    connection_id: String,
    channel_binding: String,
    session_ref: String,
}

pub(super) async fn admit(State(api): State<Arc<WebApi>>, request: Request) -> Response {
    let admission = match read_chat_body::<AdmissionRequest>(request).await {
        Ok(value) if base64_token(&value.session_ref, 43) => value,
        Ok(_) => return error(StatusCode::UNPROCESSABLE_ENTITY, "invalid_body"),
        Err((status, code)) => return error(status, code),
    };
    let Some(chat) = &api.chat else {
        return control(Outcome::Unavailable, 0);
    };
    match chat.issue_admission(&admission.session_ref) {
        Some(ticket) => no_store((StatusCode::OK, Json(json!({"ticket": ticket}))).into_response()),
        None => control(Outcome::ChatCapacity, 0),
    }
}

// A stale website account policy may need an upstream lookup. Verify the live
// encrypted exchange before MikData starts that work.
pub(super) async fn binding(State(api): State<Arc<WebApi>>, request: Request) -> Response {
    let binding = match read_chat_body::<BindingRequest>(request).await {
        Ok(value)
            if base64_token(&value.connection_id, 43)
                && base64_token(&value.channel_binding, 64)
                && base64_token(&value.session_ref, 43) =>
        {
            value
        }
        Ok(_) => return error(StatusCode::UNPROCESSABLE_ENTITY, "invalid_body"),
        Err((status, code)) => return error(status, code),
    };
    let Some(chat) = &api.chat else {
        return control(Outcome::Unavailable, 0);
    };
    if chat.has_binding(
        &binding.connection_id,
        &binding.channel_binding,
        &binding.session_ref,
    ) {
        no_store(StatusCode::NO_CONTENT.into_response())
    } else {
        control(Outcome::ConnectionUnavailable, 0)
    }
}

pub(super) async fn authorize(State(api): State<Arc<WebApi>>, request: Request) -> Response {
    let grant = match read_chat_body::<Grant>(request).await {
        Ok(value) => value,
        Err((status, code)) => return error(status, code),
    };
    let queried_at = now();
    if !valid_grant(&grant, queried_at) {
        return control(Outcome::Unavailable, 0);
    }
    let Some(chat) = &api.chat else {
        return control(Outcome::Unavailable, 0);
    };
    if !chat.has_binding(
        &grant.connection_id,
        &grant.channel_binding,
        &grant.session_ref,
    ) {
        return control(Outcome::ConnectionUnavailable, 0);
    }
    let Ok(account) = api
        .access
        .account(&grant.player_uuid, grant.player_name.clone())
        .await
    else {
        return control(Outcome::Busy, 0);
    };
    let (outcome, last_activity_at) =
        chat.authorize(grant, &account.policy, account.staff(), queried_at);
    control(outcome, last_activity_at)
}

pub(super) async fn revoke(State(api): State<Arc<WebApi>>, request: Request) -> Response {
    #[derive(Deserialize)]
    #[serde(rename_all = "camelCase", deny_unknown_fields)]
    struct Revocation {
        session_refs: Vec<String>,
    }
    let refs = match read_chat_body::<Revocation>(request).await {
        Ok(value)
            if value.session_refs.len() <= 128
                && value.session_refs.iter().all(|id| base64_token(id, 43)) =>
        {
            value.session_refs
        }
        Ok(_) => return error(StatusCode::UNPROCESSABLE_ENTITY, "invalid_body"),
        Err((status, code)) => return error(status, code),
    };
    let Some(chat) = &api.chat else {
        return control(Outcome::Unavailable, 0);
    };
    chat.revoke(refs);
    control(Outcome::Accepted, 0)
}

async fn read_chat_body<T: DeserializeOwned>(
    request: Request,
) -> Result<T, (StatusCode, &'static str)> {
    if !request
        .headers()
        .get(header::CONTENT_TYPE)
        .is_some_and(|value| value.as_bytes().eq_ignore_ascii_case(b"application/json"))
    {
        return Err((StatusCode::UNSUPPORTED_MEDIA_TYPE, "unsupported_media_type"));
    }
    let body = match timeout(
        Duration::from_secs(2),
        to_bytes(request.into_body(), 16_384),
    )
    .await
    {
        Ok(Ok(body)) => body,
        Ok(Err(_)) => return Err((StatusCode::PAYLOAD_TOO_LARGE, "body_too_large")),
        Err(_) => return Err((StatusCode::REQUEST_TIMEOUT, "request_timeout")),
    };
    if body.iter().find(|b| !b.is_ascii_whitespace()) != Some(&b'{') {
        return Err((StatusCode::UNPROCESSABLE_ENTITY, "invalid_body"));
    }
    serde_json::from_slice(&body).map_err(|_| (StatusCode::UNPROCESSABLE_ENTITY, "invalid_body"))
}

fn control(outcome: Outcome, last_activity_at: i64) -> Response {
    let (status, code) = match outcome {
        Outcome::Accepted => (StatusCode::OK, ""),
        Outcome::ConnectionUnavailable => (StatusCode::CONFLICT, "connection_unavailable"),
        Outcome::Forbidden => (StatusCode::FORBIDDEN, "chat_forbidden"),
        Outcome::SessionChanged => (StatusCode::CONFLICT, "session_changed"),
        Outcome::ChatCapacity => (StatusCode::TOO_MANY_REQUESTS, "chat_capacity"),
        Outcome::ConnectionLimit => (StatusCode::TOO_MANY_REQUESTS, "connection_limit"),
        Outcome::Busy => (StatusCode::SERVICE_UNAVAILABLE, "chat_busy"),
        Outcome::Unavailable => (StatusCode::SERVICE_UNAVAILABLE, "chat_unavailable"),
    };
    let mut body = json!({"ok": status == StatusCode::OK, "lastActivityAt": last_activity_at});
    if !code.is_empty() {
        body["error"] = code.into();
    }
    no_store((status, Json(body)).into_response())
}
