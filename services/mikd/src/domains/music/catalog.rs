//! A catalog cursor is a short-lived capability, never a provider cursor.
use super::{
    Media, Source, failure,
    identity::IdentityStore,
    invalid,
    library::Library,
    media::ReadyTracks,
    track::{TrackId, TrackRecord, search_rank, status},
};
use mik_protocol::music::{
    MusicCatalogPage, MusicCatalogQuery, MusicCollectionPage, MusicCollectionQuery, MusicTrackData,
    MusicTrackQuery, MusicTracks,
    music_catalog_query::Scope,
    music_failure::Code,
    music_track_data::{Availability, State},
};
use std::{
    collections::{BTreeMap, HashMap, VecDeque},
    io,
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};
use uuid::Uuid;

const PAGE: usize = 24; // normalized fields guarantee this page is <128 KiB even in UTF-8
const RESULTS: usize = 384;
const SNAPSHOT_BYTES: usize = 2 * 1024 * 1024;
const CURSORS: usize = 32;
const CURSOR_BYTES: usize = 8 * 1024 * 1024;
const TTL: Duration = Duration::from_secs(120);

#[derive(PartialEq, Eq)]
enum Query {
    List(String, Scope),
    Collection(String),
}

enum Row {
    Known(MusicTrackData),
    Discovered(TrackRecord),
}

struct Snapshot {
    rows: VecDeque<Row>,
    title: String,
    partial: bool,
}

enum Position {
    Browse {
        revision: (Uuid, u64, Uuid),
        after: String,
    },
    Snapshot(Snapshot),
}

impl Position {
    fn retained_bytes(&self) -> usize {
        let snapshot = match self {
            Self::Browse { after, .. } => return after.capacity(),
            Self::Snapshot(snapshot) => snapshot,
        };
        snapshot.title.capacity()
            + snapshot.rows.capacity() * size_of::<Row>()
            + snapshot
                .rows
                .iter()
                .map(|row| match row {
                    Row::Known(track) => {
                        track.track_id.capacity()
                            + track.title.capacity()
                            + track.artist.capacity()
                            + track.album.capacity()
                            + track.original_author.as_ref().map_or(0, String::capacity)
                    }
                    Row::Discovered(track) => {
                        track.key.platform.capacity()
                            + track.key.id.capacity()
                            + track.provider.capacity()
                            + track.info_json.capacity()
                            + track.title.capacity()
                            + track.artist.capacity()
                            + track.album.capacity()
                    }
                })
                .sum::<usize>()
    }
}

struct Cursor {
    query: Query,
    position: Position,
    expires: Instant,
    bytes: usize,
}

#[derive(Default)]
pub(super) struct Cursors(Mutex<HashMap<Uuid, Cursor>>);

impl Cursors {
    pub(super) fn prune_expired(&self, now: Instant) {
        if let Ok(mut cursors) = self.0.lock() {
            cursors.retain(|_, entry| entry.expires > now);
        }
    }

    fn take(&self, token: &[u8], query: &Query) -> io::Result<Option<Cursor>> {
        if token.is_empty() {
            return Ok(None);
        }
        let id = Uuid::from_slice(token).map_err(|_| failure(Code::CursorExpired))?;
        let mut cursors = self
            .0
            .lock()
            .map_err(|_| io::Error::other("music state lock unavailable"))?;
        if !cursors
            .get(&id)
            .is_some_and(|entry| entry.query == *query && entry.expires > Instant::now())
        {
            return Err(failure(Code::CursorExpired));
        }
        Ok(cursors.remove(&id))
    }

    fn save(&self, query: Query, position: Position, expires: Instant) -> io::Result<Vec<u8>> {
        let bytes = position.retained_bytes()
            + match &query {
                Query::List(text, _) | Query::Collection(text) => text.capacity(),
            };
        if bytes > CURSOR_BYTES {
            return Err(failure(Code::Busy));
        }
        let mut cursors = self
            .0
            .lock()
            .map_err(|_| io::Error::other("music state lock unavailable"))?;
        let mut total = bytes + cursors.values().map(|entry| entry.bytes).sum::<usize>();
        while cursors.len() >= CURSORS || total > CURSOR_BYTES {
            let Some((oldest, size)) = cursors
                .iter()
                .min_by_key(|(_, entry)| entry.expires)
                .map(|(id, entry)| (*id, entry.bytes))
            else {
                break;
            };
            cursors.remove(&oldest);
            total -= size;
        }
        let id = Uuid::new_v4();
        cursors.insert(
            id,
            Cursor {
                query,
                position,
                expires,
                bytes,
            },
        );
        Ok(id.as_bytes().to_vec())
    }
}

pub(super) struct Catalog<'a> {
    pub library: &'a Library,
    pub identities: &'a IdentityStore,
    pub source: Option<&'a Source>,
    pub media: Option<&'a Media>,
    pub cursors: &'a Cursors,
}

impl Catalog<'_> {
    async fn ready(&self) -> Arc<ReadyTracks> {
        match self.media {
            Some(media) => media.ready().await,
            None => Arc::default(),
        }
    }

    pub async fn list(&self, request: MusicCatalogQuery) -> io::Result<MusicCatalogPage> {
        if request.query.len() > 768 {
            return Err(invalid("music query too long"));
        }
        let scope = Scope::try_from(request.scope).map_err(|_| invalid("invalid catalog scope"))?;
        let keyword = request.query.trim();
        let query = Query::List(keyword.into(), scope);
        let cursor = self.cursors.take(&request.cursor, &query)?;
        let expires = cursor
            .as_ref()
            .map_or_else(|| Instant::now() + TTL, |cursor| cursor.expires);
        let position = cursor.map(|cursor| cursor.position);
        if keyword.is_empty() {
            let ready = self.ready().await;
            let (after, previous) = match position {
                Some(Position::Browse { revision, after }) => (after, Some(revision)),
                _ => (String::new(), None),
            };
            let (local, mut tracks) = self.library.browse(&after, PAGE + 1)?;
            let identities = self.identities.revision();
            let revision = (local, identities, ready.revision);
            if previous.is_some_and(|old| old != revision) {
                return Err(failure(Code::CursorExpired));
            }
            let mut remote = self.identities.ready_page(ready, after, PAGE + 1).await?;
            if local != self.library.revision()? || identities != self.identities.revision() {
                return Err(failure(Code::CursorExpired));
            }
            tracks.append(&mut remote);
            tracks.sort_unstable_by(|a, b| a.track_id.cmp(&b.track_id));
            let next_cursor = if tracks.len() > PAGE {
                tracks.truncate(PAGE);
                let after = tracks[PAGE - 1].track_id.clone();
                self.cursors
                    .save(query, Position::Browse { revision, after }, expires)?
            } else {
                Vec::new()
            };
            return Ok(MusicCatalogPage {
                tracks,
                next_cursor,
                partial: false,
            });
        }
        let snapshot = match position {
            Some(Position::Snapshot(snapshot)) => snapshot,
            _ => self.search(keyword, scope).await?,
        };
        self.page(query, snapshot, expires)
            .await
            .map(|(_, page)| page)
    }

    async fn search(&self, keyword: &str, scope: Scope) -> io::Result<Snapshot> {
        let discovery = async {
            match (scope, self.source) {
                (Scope::All, Some(source)) => source.discover(keyword).await,
                _ => super::source::Discovery::default(),
            }
        };
        let cache = async {
            let ready = self.ready().await;
            self.identities
                .search(keyword.to_owned(), ready, scope == Scope::Ready, RESULTS)
                .await
        };
        let (discovery, known) = tokio::join!(discovery, cache);
        let (mut known, known_partial) = known?;
        let (local, local_partial) = self.library.search(keyword, RESULTS)?;
        let mut rows = BTreeMap::new();
        let mut partial = discovery.partial || known_partial || local_partial;
        for track in local {
            rows.insert(
                (
                    search_rank(
                        keyword,
                        &track.title,
                        &track.artist,
                        &track.album,
                        track.original_author.as_deref().unwrap_or(""),
                    ),
                    track.track_id.clone(),
                ),
                Row::Known(track),
            );
        }
        let records = self
            .identities
            .summaries_by_key(discovery.tracks, |track| &track.key)
            .await?;
        let mut size = 0;
        for (track, row) in records {
            let rank_key = search_rank(keyword, &track.title, &track.artist, &track.album, "")
                .or(Some(u32::MAX));
            if let Some(row) = row {
                if row.retired {
                    continue;
                }
                let id = row.id.to_string();
                let existing = known.remove(&id);
                // Discovering an existing key can supply new resolver metadata or change providers.
                // Refresh it only when this row is published, just like a newly discovered identity.
                if size + track.info_json.len() <= SNAPSHOT_BYTES {
                    size += track.info_json.len();
                    rows.insert((rank_key, id), Row::Discovered(track));
                } else {
                    rows.insert(
                        (rank_key, id),
                        Row::Known(existing.unwrap_or_else(|| {
                            row.record.display(row.id, Availability::NeedsPreparation)
                        })),
                    );
                }
            } else if size + track.info_json.len() <= SNAPSHOT_BYTES {
                size += track.info_json.len();
                let key = format!("~{}:{}", track.key.platform, track.key.id);
                rows.insert((rank_key, key), Row::Discovered(track));
            } else {
                partial = true;
            }
        }
        for (id, track) in known {
            rows.insert(
                (
                    search_rank(keyword, &track.title, &track.artist, &track.album, ""),
                    id,
                ),
                Row::Known(track),
            );
        }
        partial |= rows.len() > RESULTS;
        Ok(Snapshot {
            rows: rows.into_values().take(RESULTS).collect(),
            title: String::new(),
            partial,
        })
    }

    pub async fn collection(
        &self,
        request: MusicCollectionQuery,
    ) -> io::Result<MusicCollectionPage> {
        let query = Query::Collection(request.reference);
        let cursor = self.cursors.take(&request.cursor, &query)?;
        let expires = cursor
            .as_ref()
            .map_or_else(|| Instant::now() + TTL, |cursor| cursor.expires);
        let snapshot = if let Some(Cursor {
            position: Position::Snapshot(snapshot),
            ..
        }) = cursor
        {
            snapshot
        } else {
            let Query::Collection(reference) = &query else {
                return Err(invalid("invalid collection query"));
            };
            let collection = self
                .source
                .ok_or_else(|| failure(Code::Unavailable))?
                .collection(reference, RESULTS)
                .await?;
            let mut size = 0;
            let mut partial = collection.discovery.partial;
            let mut rows = VecDeque::new();
            for track in collection.discovery.tracks {
                size += track.info_json.len();
                if size > SNAPSHOT_BYTES || rows.len() >= RESULTS {
                    partial = true;
                    break;
                }
                rows.push_back(Row::Discovered(track));
            }
            Snapshot {
                rows,
                title: super::track::label(&collection.title),
                partial,
            }
        };
        let (title, page) = self.page(query, snapshot, expires).await?;
        Ok(MusicCollectionPage {
            title,
            page: Some(page),
        })
    }

    async fn page(
        &self,
        query: Query,
        mut snapshot: Snapshot,
        expires: Instant,
    ) -> io::Result<(String, MusicCatalogPage)> {
        let mut ordered = Vec::new();
        let mut candidates = Vec::new();
        for row in snapshot.rows.drain(..snapshot.rows.len().min(PAGE)) {
            match row {
                Row::Known(track) => ordered.push(Some(track)),
                Row::Discovered(track) => {
                    ordered.push(None);
                    candidates.push(track);
                }
            }
        }
        let ready = self.ready().await;
        let mut published = self.identities.publish(candidates).await?.into_iter();
        let mut tracks = Vec::new();
        for slot in ordered {
            if let Some(track) = slot {
                tracks.push(track);
            } else if let Some(Some(row)) = published.next() {
                if !row.retired {
                    tracks.push(row.display(ready.tracks.contains(&row.record.key)));
                }
            } else {
                snapshot.partial = true;
            }
        }
        let partial = snapshot.partial;
        let (title, next_cursor) = if snapshot.rows.is_empty() {
            (snapshot.title, Vec::new())
        } else {
            let title = snapshot.title.clone();
            let cursor = self
                .cursors
                .save(query, Position::Snapshot(snapshot), expires)?;
            (title, cursor)
        };
        Ok((
            title,
            MusicCatalogPage {
                tracks,
                next_cursor,
                partial,
            },
        ))
    }

    pub async fn tracks(&self, request: MusicTrackQuery) -> io::Result<MusicTracks> {
        if request.track_ids.is_empty() || request.track_ids.len() > PAGE {
            return Err(invalid("invalid music track batch"));
        }
        let ids = request
            .track_ids
            .iter()
            .map(|id| TrackId::parse(id))
            .collect::<io::Result<Vec<_>>>()?;
        let ready = self.ready().await;
        let rows = self.identities.summaries_by_id(ids).await?;
        let tracks = rows
            .into_iter()
            .map(|(id, row)| {
                Ok(self
                    .library
                    .track(id)?
                    .or_else(|| row.map(|row| row.display(ready.tracks.contains(&row.record.key))))
                    .unwrap_or_else(|| status(id, State::Unknown, Availability::Unavailable)))
            })
            .collect::<io::Result<_>>()?;
        Ok(MusicTracks { tracks })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domains::music::track::TrackRef;

    #[test]
    fn large_searches_evict_the_oldest_cursor_before_the_count_limit() {
        let cursors = Cursors::default();
        let query = || Query::List("song".into(), Scope::All);
        let expiry = Instant::now() + TTL;
        let info = serde_json::json!({"credits": "x".repeat(23 * 1024)}).to_string();
        let mut tokens = Vec::new();
        for index in 0..5 {
            let rows = (0..80)
                .map(|id| {
                    Row::Discovered(TrackRecord {
                        key: TrackRef::new("demo", id.to_string()).unwrap(),
                        provider: "source".into(),
                        info_json: info.clone(),
                        title: "song".into(),
                        artist: String::new(),
                        album: String::new(),
                        duration_ms: None,
                    })
                })
                .collect();
            tokens.push(
                cursors
                    .save(
                        query(),
                        Position::Snapshot(Snapshot {
                            rows,
                            title: String::new(),
                            partial: false,
                        }),
                        expiry + Duration::from_secs(index),
                    )
                    .unwrap(),
            );
        }
        assert!(cursors.take(&tokens[0], &query()).is_err());
        assert!(cursors.take(&tokens[1], &query()).unwrap().is_some());
        cursors.prune_expired(expiry + Duration::from_secs(3));
        assert!(cursors.take(&tokens[3], &query()).is_err());
        assert!(cursors.take(&tokens[4], &query()).unwrap().is_some());
    }
}
