//! Persistent mapping from upstream locators to stable track IDs.
mod database;

use super::{
    media::ReadyTracks,
    track::{ResolverInput, TrackId, TrackRecord, TrackRef, search_rank},
};
use async_sqlite::{
    ClientBuilder,
    rusqlite::{self, OptionalExtension, params, params_from_iter},
};
use database::{Database, check_cancelled};
use mik_protocol::music::{
    MusicTrackData,
    music_track_data::{Availability, State},
};
use std::{
    collections::BTreeMap,
    io,
    path::Path,
    sync::{
        Arc,
        atomic::{AtomicU64, Ordering},
    },
};
use uuid::Uuid;

pub(super) const FILE: &str = "identities.sqlite3";
const MAX_IDENTITIES: i64 = 50_000;
const COLUMNS: &str =
    "id, namespace, source_key, provider, music_info, title, artist, album, duration_ms, retired";
const SUMMARY_COLUMNS: &str =
    "id, namespace, source_key, '', '', title, artist, album, duration_ms, retired";

pub(super) struct IdentityStore(Database, Arc<AtomicU64>);

pub(super) struct Registered {
    pub id: TrackId,
    pub record: TrackRecord,
    pub retired: bool,
}

impl Registered {
    pub fn display(&self, ready: bool) -> MusicTrackData {
        let availability = if self.retired {
            Availability::Unavailable
        } else if ready {
            Availability::Ready
        } else {
            Availability::NeedsPreparation
        };
        let mut row = self.record.display(self.id, availability);
        if self.retired {
            row.state = State::Retired.into();
        }
        row
    }
}

impl IdentityStore {
    pub async fn open(path: &Path) -> io::Result<Self> {
        let db = ClientBuilder::new()
            .path(path)
            .open()
            .await
            .map_err(io::Error::other)?;
        db.conn(|db| {
            db.execute_batch(
                "PRAGMA journal_mode=WAL;
            CREATE TABLE IF NOT EXISTS identities (
                id TEXT PRIMARY KEY NOT NULL,
                namespace TEXT NOT NULL,
                source_key TEXT NOT NULL,
                provider TEXT NOT NULL,
                music_info TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                album TEXT NOT NULL,
                duration_ms INTEGER,
                retired INTEGER NOT NULL DEFAULT 0 CHECK(retired IN (0,1)),
                UNIQUE(namespace, source_key)
            ) STRICT;
            CREATE INDEX IF NOT EXISTS identities_by_provider ON identities(provider, id);",
            )
        })
        .await
        .map_err(io::Error::other)?;
        Ok(Self(Database::new(db, 16), Arc::default()))
    }

    pub async fn close(&self) -> io::Result<()> {
        self.0.close().await
    }

    /// Commit only rows in the page about to be delivered, before exposing IDs.
    pub async fn publish(&self, records: Vec<TrackRecord>) -> io::Result<Vec<Option<Registered>>> {
        if records.is_empty() {
            return Ok(Vec::new());
        }
        self.0.call(move |db, cancel| {
            let tx = db.transaction()?;
            let mut count: i64 = tx.query_row("SELECT COUNT(*) FROM identities", [], |row| row.get(0))?;
            let mut output = Vec::with_capacity(records.len());
            {
                let mut by_key = tx.prepare_cached("SELECT id, retired FROM identities WHERE namespace=?1 AND source_key=?2")?;
                let mut upsert = tx.prepare_cached(
                    "INSERT INTO identities (id, namespace, source_key, provider, music_info, title, artist, album, duration_ms) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)
                    ON CONFLICT(namespace,source_key) DO UPDATE SET
                        provider=excluded.provider, music_info=excluded.music_info, title=excluded.title,
                        artist=excluded.artist, album=excluded.album, duration_ms=excluded.duration_ms",
                )?;
                for record in records {
                    check_cancelled(cancel)?;
                    let known = by_key.query_row(params![record.key.platform, record.key.id], |row| Ok((row.get::<_, String>(0)?, row.get::<_, bool>(1)?))).optional()?;
                    let id = match known {
                        Some((value, retired)) => {
                            let id = parse_id(&value)?;
                            if retired { output.push(Some(Registered { id, record, retired })); continue; }
                            id
                        }
                        None if count >= MAX_IDENTITIES => {
                            output.push(None);
                            continue;
                        }
                        None => { count += 1; TrackId(Uuid::new_v4()) }
                    };
                    upsert.execute(params![id.to_string(), record.key.platform, record.key.id,
                        record.provider, record.info_json, record.title, record.artist, record.album, record.duration_ms])?;
                    output.push(Some(Registered { id, record, retired: false }));
                }
            }
            tx.commit()?;
            Ok(output)
        }).await
    }

    pub async fn track(&self, id: TrackId) -> io::Result<Option<Registered>> {
        self.0
            .call(move |db, _| {
                db.prepare_cached(&format!("SELECT {COLUMNS} FROM identities WHERE id=?1"))?
                    .query_row([id.to_string()], read)
                    .optional()
            })
            .await
    }

    pub async fn summaries_by_id(
        &self,
        ids: Vec<TrackId>,
    ) -> io::Result<Vec<(TrackId, Option<Registered>)>> {
        self.0
            .call(move |db, cancel| {
                let mut query = db.prepare_cached(&format!(
                    "SELECT {SUMMARY_COLUMNS} FROM identities WHERE id=?1"
                ))?;
                ids.into_iter()
                    .map(|id| {
                        check_cancelled(cancel)?;
                        Ok((id, query.query_row([id.to_string()], read).optional()?))
                    })
                    .collect()
            })
            .await
    }

    pub async fn summaries_by_key<T: Send + 'static>(
        &self,
        items: Vec<T>,
        key_of: fn(&T) -> &TrackRef,
    ) -> io::Result<Vec<(T, Option<Registered>)>> {
        if items.is_empty() {
            return Ok(Vec::new());
        }
        self.0
            .call(move |db, cancel| {
                let mut query = db.prepare_cached(&format!(
                    "SELECT {SUMMARY_COLUMNS} FROM identities WHERE namespace=?1 AND source_key=?2"
                ))?;
                items
                    .into_iter()
                    .map(|item| {
                        check_cancelled(cancel)?;
                        let key = key_of(&item);
                        let row = query
                            .query_row(params![key.platform, key.id], read)
                            .optional()?;
                        Ok((item, row))
                    })
                    .collect()
            })
            .await
    }

    pub fn revision(&self) -> u64 {
        self.1.load(Ordering::Acquire)
    }

    pub async fn set_retired(&self, id: TrackId, retired: bool) -> io::Result<()> {
        let revision = self.1.clone();
        let changed = self
            .0
            .call(move |db, _| {
                let changed = db.execute(
                    "UPDATE identities SET retired=?2 WHERE id=?1",
                    params![id.to_string(), retired],
                )?;
                if changed > 0 {
                    revision.fetch_add(1, Ordering::Release);
                }
                Ok(changed)
            })
            .await?;
        if changed == 0 {
            return Err(super::failure(
                mik_protocol::music::music_failure::Code::NotFound,
            ));
        }
        Ok(())
    }

    pub async fn registered_page(
        &self,
        keyword: String,
        after: String,
        provider: Option<String>,
        count: usize,
    ) -> io::Result<Vec<MusicTrackData>> {
        self.0
            .call(move |db, cancel| {
                let filter = if provider.is_some() {
                    " AND provider=?2"
                } else {
                    ""
                };
                let mut query = db.prepare_cached(&format!(
                    "SELECT {SUMMARY_COLUMNS} FROM identities WHERE id>?1{filter} ORDER BY id"
                ))?;
                let mut rows =
                    query.query(params_from_iter(std::iter::once(after).chain(provider)))?;
                let mut found = Vec::new();
                while found.len() < count
                    && let Some(row) = rows.next()?
                {
                    check_cancelled(cancel)?;
                    let row = read(row)?;
                    let track = row.display(false);
                    if search_rank(&keyword, &track.title, &track.artist, &track.album, "")
                        .is_some()
                    {
                        found.push(track);
                    }
                }
                Ok(found)
            })
            .await
    }

    pub async fn ready_page(
        &self,
        ready: Arc<ReadyTracks>,
        after: String,
        limit: usize,
    ) -> io::Result<Vec<MusicTrackData>> {
        self.0
            .call(move |db, cancel| {
                let mut query = db.prepare_cached(&format!(
                    "SELECT {SUMMARY_COLUMNS} FROM identities
                 WHERE namespace=?1 AND source_key=?2 AND retired=0 AND id>?3"
                ))?;
                let mut found = BTreeMap::new();
                for key in &ready.tracks {
                    check_cancelled(cancel)?;
                    if let Some(row) = query
                        .query_row(params![key.platform, key.id, after], read)
                        .optional()?
                    {
                        found.insert(row.id, row.display(true));
                        if found.len() > limit {
                            found.pop_last();
                        }
                    }
                }
                Ok(found.into_values().collect())
            })
            .await
    }

    pub async fn search(
        &self,
        keyword: String,
        ready: Arc<ReadyTracks>,
        ready_only: bool,
        limit: usize,
    ) -> io::Result<(BTreeMap<String, MusicTrackData>, bool)> {
        self.0
            .call(move |db, cancel| {
                let mut query = db.prepare_cached(&format!(
                    "SELECT {SUMMARY_COLUMNS} FROM identities WHERE retired=0"
                ))?;
                let mut rows = query.query([])?;
                let mut found = BTreeMap::new();
                let mut partial = false;
                while let Some(row) = rows.next()? {
                    check_cancelled(cancel)?;
                    let record = read(row)?;
                    let is_ready = ready.tracks.contains(&record.record.key);
                    if ready_only && !is_ready {
                        continue;
                    }
                    let track = record.display(is_ready);
                    if let Some(score) =
                        search_rank(&keyword, &track.title, &track.artist, &track.album, "")
                    {
                        found.insert((score, record.id), track);
                        if found.len() > limit {
                            found.pop_last();
                            partial = true;
                        }
                    }
                }
                Ok((
                    found
                        .into_values()
                        .map(|row| (row.track_id.clone(), row))
                        .collect(),
                    partial,
                ))
            })
            .await
    }

    pub async fn resolver_input(&self, key: &TrackRef) -> io::Result<Option<ResolverInput>> {
        let key = key.clone();
        let stored = self
            .0
            .call(move |db, _| {
                db.prepare_cached(
                "SELECT provider, music_info FROM identities WHERE namespace=?1 AND source_key=?2",
            )?.query_row(params![key.platform, key.id], |row| {
                Ok((row.get::<_, String>(0)?, row.get::<_, String>(1)?))
            }).optional()
            })
            .await?;
        stored
            .map(|(provider, info)| {
                Ok(ResolverInput {
                    provider,
                    info: serde_json::from_str(&info).map_err(io::Error::other)?,
                })
            })
            .transpose()
    }
}

fn parse_id(value: &str) -> rusqlite::Result<TrackId> {
    TrackId::parse(value).map_err(|error| {
        rusqlite::Error::FromSqlConversionFailure(0, rusqlite::types::Type::Text, Box::new(error))
    })
}

fn read(row: &rusqlite::Row<'_>) -> rusqlite::Result<Registered> {
    let key = TrackRef::new(row.get_ref(1)?.as_str()?, row.get(2)?)
        .ok_or(rusqlite::Error::InvalidQuery)?;
    Ok(Registered {
        id: parse_id(row.get_ref(0)?.as_str()?)?,
        retired: row.get(9)?,
        record: TrackRecord {
            key,
            provider: row.get(3)?,
            info_json: row.get(4)?,
            title: row.get(5)?,
            artist: row.get(6)?,
            album: row.get(7)?,
            duration_ms: row.get(8)?,
        },
    })
}
