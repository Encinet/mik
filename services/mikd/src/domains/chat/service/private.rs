use super::ChatService;
use crate::domains::chat::{
    Committed, HistoryError,
    history::{SendReceipt, next_order},
    model::{Destination, destination, validate_event},
    now,
};
use mik_protocol::wire::ChatEvent;
use std::{
    collections::HashMap,
    sync::Arc,
    time::{Duration, Instant},
};

#[derive(Default)]
pub(super) struct PrivateDeliveries {
    recent: HashMap<String, (Instant, String, String)>,
    last_order: Option<String>,
}

impl ChatService {
    pub(super) fn private_receipt(
        &self,
        key: &str,
        fingerprint: &str,
    ) -> Result<Option<String>, HistoryError> {
        let state = self
            .private_deliveries
            .lock()
            .map_err(|_| HistoryError::Busy)?;
        if let Some((at, previous, id)) = state.recent.get(key)
            && at.elapsed() < Duration::from_secs(120)
        {
            return if previous == fingerprint {
                Ok(Some(id.clone()))
            } else {
                Err(HistoryError::Conflict)
            };
        }
        Ok(None)
    }

    // Only retry metadata lives here. Private records never enter the SQLite writer.
    pub(super) fn private_live(
        &self,
        mut entry: ChatEvent,
        receipt: Option<SendReceipt>,
        digest: &str,
        paper_only: bool,
    ) -> Result<String, HistoryError> {
        validate_event(&mut entry)?;
        let Some(record) = &entry.record else {
            return Err(HistoryError::Invalid("missing record"));
        };
        let Destination::Private { author, .. } = destination(record)? else {
            return Err(HistoryError::Invalid("private destination required"));
        };
        let key = format!(
            "{}:{}:{}",
            record.platform,
            author.id,
            receipt
                .as_ref()
                .map_or(entry.message_id.as_str(), |r| &r.request_id)
        );
        let mut state = self
            .private_deliveries
            .lock()
            .map_err(|_| HistoryError::Busy)?;
        state
            .recent
            .retain(|_, (start, _, _)| start.elapsed() < Duration::from_secs(120));
        if let Some((_, old, id)) = state.recent.get(&key) {
            return if old == digest {
                Ok(id.clone())
            } else {
                Err(HistoryError::Conflict)
            };
        }
        if state.recent.len() >= 4096 {
            return Err(HistoryError::Busy);
        }
        let id = entry.message_id.clone();
        let order = next_order(state.last_order.as_deref(), now())?;
        state.last_order = Some(order.clone());
        state
            .recent
            .insert(key, (Instant::now(), digest.to_owned(), id.clone()));
        drop(state);
        let event = Arc::new(Committed {
            cursor: 0,
            source: None,
            entry,
            order_key: order,
            expires_at: 0,
            receipt,
        });
        if !paper_only && let Some(web) = self.live.web.get() {
            (web.publish)(event.clone());
        }
        drop(self.live.subscribers.send(event));
        Ok(id)
    }
}
