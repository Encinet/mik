use super::{
    model::{Destination, destination, player_snapshot, visibility_allows},
    presence::{GameView, active_web_players},
};
use crate::domains::community::BindingIndex;
use mik_protocol::wire::{ChatEvent, ChatPlayer, ChatVisibility, ChatWebPeer, chat_record::Kind};
use regex::Regex;
use std::{collections::HashMap, ops::Range, sync::LazyLock};

pub(super) const RESOLUTION_LIMIT: usize = 64;

// East Asian prose may touch a handle without a space, as on Paper.
#[expect(clippy::expect_used, reason = "Static mention boundary pattern")]
static WORD: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^[\p{L}\p{Nd}\p{Mn}\p{Mc}_--[\p{Han}\p{Hiragana}\p{Katakana}\p{Hangul}]]$")
        .expect("mention word character pattern")
});

fn word(ch: char) -> bool {
    if ch.is_ascii() {
        ch.is_ascii_alphanumeric() || ch == '_'
    } else {
        WORD.is_match(ch.encode_utf8(&mut [0; 4]))
    }
}

pub(super) fn starts(text: &str, range: Range<usize>) -> impl Iterator<Item = usize> {
    text[range.clone()]
        .match_indices('@')
        .filter_map(move |(offset, _)| {
            let start = range.start + offset;
            (!text[..start].ends_with(|ch| word(ch) || "@/:#".contains(ch))).then_some(start)
        })
}

pub(super) fn boundary(rest: &str) -> bool {
    !rest.starts_with(|ch| word(ch) || ch == '@')
        && !rest.strip_prefix(':').is_some_and(|tail| {
            tail.starts_with(|ch: char| ch.is_ascii_alphanumeric() || ch == '[')
        })
}

// Simple case equivalence compares one scalar at a time, preserving source byte offsets.
fn fold(ch: char) -> char {
    let mut upper = ch.to_uppercase();
    let first = upper.next().unwrap_or(ch);
    let single = if upper.next().is_none() { first } else { ch };
    single.to_lowercase().next().unwrap_or(single)
}

/// Resolves Minecraft account names against the audience of an already restricted event.
pub(super) struct Lookup<'a> {
    game: &'a GameView,
    web: &'a [ChatWebPeer],
    bindings: Option<&'a BindingIndex>,
    author: Option<&'a str>,
    destination: Destination<'a>,
    visibility: Option<&'a ChatVisibility>,
    names: Option<HashMap<String, Option<&'a ChatPlayer>>>,
}

impl<'a> Lookup<'a> {
    pub(super) fn new(
        entry: &'a ChatEvent,
        game: Option<&'a GameView>,
        web: &'a [ChatWebPeer],
        bindings: Option<&'a BindingIndex>,
    ) -> Option<Self> {
        let record = entry.record.as_ref()?;
        let Kind::User(user) = record.kind.as_ref()? else {
            return None;
        };
        Some(Self {
            game: game?,
            web,
            bindings,
            author: user
                .author
                .as_ref()
                .and_then(player_snapshot)
                .map(|player| player.id.as_str()),
            destination: destination(record).ok()?,
            visibility: entry.visibility.as_ref(),
            names: None,
        })
    }

    pub(super) fn resolve(
        &mut self,
        text: &str,
        range: Range<usize>,
    ) -> Option<(usize, ChatPlayer)> {
        let tail = text[range.clone()].trim_start_matches([' ', '\t']);
        let start = range.end - tail.len();
        let names = self.names.get_or_insert_with(|| {
            let mut names = HashMap::new();
            for peer in self.game.peers(self.author.unwrap_or_default(), self.web) {
                let id = peer.player.id.as_str();
                if Some(id) != self.author
                    && self.destination.includes(id, peer.staff)
                    && visibility_allows(self.visibility, id)
                {
                    names
                        .entry(peer.player.name.chars().map(fold).collect())
                        .and_modify(|owner| *owner = None)
                        .or_insert(Some(peer.player));
                }
            }
            names
        });
        let mut key = String::new();
        let mut best = None;
        let mut units = 0;
        let mut ambiguous = false;
        for (offset, ch) in tail.char_indices() {
            units += ch.len_utf16();
            if units > 64 {
                break;
            }
            key.push(fold(ch));
            let end = start + offset + ch.len_utf8();
            if boundary(&text[end..])
                && let Some(owner) = names.get(&key)
            {
                ambiguous |= owner.is_none();
                if let Some(player) = owner {
                    best = Some((end, (*player).clone()));
                }
            }
        }
        if best.is_some() || ambiguous {
            return best;
        }
        let len = tail
            .bytes()
            .take_while(|b| b.is_ascii_alphanumeric() || *b == b'_')
            .count();
        if !(1..=16).contains(&len) || !boundary(&text[start + len..]) {
            return None;
        }
        self.offline(&tail[..len])
            .map(|player| (start + len, player))
    }

    fn offline(&self, name: &str) -> Option<ChatPlayer> {
        if !matches!(self.destination, Destination::Public) || self.visibility.is_some() {
            return None;
        }
        let binding = self.bindings?.named(name)?;
        let id = binding.account.to_string();
        // An active UUID cannot be recovered via stale binding names or around visibility filters.
        if self.author == Some(id.as_str())
            || self.game.has_player(&id)
            || active_web_players(self.web).any(|player| player.id == id)
        {
            return None;
        }
        Some(ChatPlayer {
            id,
            name: binding.player_name.clone(),
        })
    }
}
