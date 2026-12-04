use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD};
use std::{
    collections::{HashMap, VecDeque},
    net::IpAddr,
    sync::Mutex,
    time::{Duration, Instant},
};

const LIFETIME: Duration = Duration::from_secs(15);
const MAX_TICKETS: usize = 64;
pub(super) const MAX_PER_LOGIN: usize = 4;
const STARTS_PER_SECOND: usize = 16;

// Only peers holding one of the listener's anonymous permits can enter this list.
#[derive(Default)]
pub(super) struct WaitingPeers(Mutex<Vec<IpAddr>>);

impl WaitingPeers {
    pub(super) fn enter(&self, address: IpAddr) -> Option<WaitingPeer<'_>> {
        let mut peers = self.0.lock().ok()?;
        if peers.iter().filter(|peer| **peer == address).count() >= 4 {
            return None;
        }
        peers.push(address);
        Some(WaitingPeer(self, address))
    }
}

pub(super) struct WaitingPeer<'a>(&'a WaitingPeers, IpAddr);

impl Drop for WaitingPeer<'_> {
    fn drop(&mut self) {
        if let Ok(mut peers) = self.0.0.lock()
            && let Some(index) = peers.iter().position(|peer| *peer == self.1)
        {
            peers.swap_remove(index);
        }
    }
}

#[derive(Default)]
pub(super) struct Admissions {
    tickets: HashMap<[u8; 32], (String, Instant)>,
    starts: VecDeque<Instant>,
}

impl Admissions {
    pub(super) fn issue(&mut self, session: &str, now: Instant) -> Option<String> {
        self.tickets.retain(|_, (_, expires)| *expires > now);
        if self.tickets.len() >= MAX_TICKETS
            || self
                .tickets
                .values()
                .filter(|(login, _)| login == session)
                .count()
                >= MAX_PER_LOGIN
        {
            return None;
        }
        let mut token = [0; 32];
        getrandom::fill(&mut token).ok()?;
        self.tickets
            .insert(token, (session.to_owned(), now + LIFETIME));
        Some(URL_SAFE_NO_PAD.encode(token))
    }

    pub(super) fn revoke(&mut self, session: &str) {
        self.tickets.retain(|_, (owner, _)| owner != session);
    }

    pub(super) fn take(&mut self, token: &[u8; 32], now: Instant) -> Option<String> {
        // A random, expired or reused ticket cannot allocate a rate-limit bucket.
        let (session, expires) = self.tickets.remove(token)?;
        if expires <= now {
            return None;
        }
        while self
            .starts
            .front()
            .is_some_and(|at| now.duration_since(*at) >= Duration::from_secs(1))
        {
            self.starts.pop_front();
        }
        if self.starts.len() >= STARTS_PER_SECOND {
            return None;
        }
        self.starts.push_back(now);
        Some(session)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn raw(encoded: &str) -> [u8; 32] {
        URL_SAFE_NO_PAD.decode(encoded).unwrap().try_into().unwrap()
    }

    #[test]
    fn unknown_expired_and_spent_tickets_never_admit_or_allocate() {
        let now = Instant::now();
        let mut admissions = Admissions::default();
        assert!(admissions.take(&[0; 32], now).is_none());
        let first = raw(&admissions.issue("login", now).unwrap());
        let expired = raw(&admissions.issue("login", now).unwrap());
        assert_eq!(admissions.take(&first, now).as_deref(), Some("login"));
        assert!(admissions.take(&first, now).is_none());
        assert!(admissions.take(&expired, now + LIFETIME).is_none());
        assert!(admissions.tickets.is_empty());
        assert_eq!(admissions.starts.len(), 1);
    }

    #[test]
    fn waiting_for_a_ticket_is_bounded_per_address_and_releases_on_disconnect() {
        let peers = WaitingPeers::default();
        let ip = IpAddr::from([127, 0, 0, 1]);
        let mut waiting: Vec<_> = (0..4).map(|_| peers.enter(ip).unwrap()).collect();
        assert!(peers.enter(ip).is_none());
        assert!(peers.enter(IpAddr::from([127, 0, 0, 2])).is_some());
        waiting.pop();
        assert!(peers.enter(ip).is_some());
    }

    #[test]
    fn issuance_and_accepted_handshakes_have_independent_bounds() {
        let now = Instant::now();
        let mut admissions = Admissions::default();
        for n in 0..MAX_TICKETS {
            admissions
                .issue(&(n / MAX_PER_LOGIN).to_string(), now)
                .unwrap();
            if n == MAX_PER_LOGIN - 1 {
                assert!(admissions.issue("0", now).is_none());
            }
        }
        assert!(admissions.issue("another", now).is_none());
        for i in 0..=STARTS_PER_SECOND {
            let token = *admissions.tickets.keys().next().unwrap();
            assert_eq!(
                admissions.take(&token, now).is_some(),
                i < STARTS_PER_SECOND
            );
        }
        let token = *admissions.tickets.keys().next().unwrap();
        assert!(
            admissions
                .take(&token, now + Duration::from_secs(1))
                .is_some()
        );
        assert!(admissions.issue("another", now + LIFETIME).is_some());
    }
}
