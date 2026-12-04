use super::{Lease, Registration, WebChat, private::uuid, request_slot};
use crate::{database::open_current, domains::chat::now};
use async_sqlite::{
    Client, ClientBuilder,
    rusqlite::{self, OpenFlags, OptionalExtension, TransactionBehavior, params},
};
use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD as BASE64};
use ml_dsa::{EncodedVerifyingKey, MlDsa87, Signature, Verifier, VerifyingKey};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use sha2::{Digest, Sha384};
use std::{io, path::Path, sync::Arc};
use uuid::Uuid;

const SCHEMA: (i32, i32) = (0x4d_49_4b_49, 1);
const MAX_VERSION: u64 = (1 << 53) - 1;
const RECENT_AUTH_MS: i64 = 5 * 60_000;
const PUBLIC_KEY_BYTES: usize = 2592;
const SIGNATURE_BYTES: usize = 4627;
const MAX_DEVICES: usize = 8;

type Reply<T> = Result<T, &'static str>;

#[derive(Debug, thiserror::Error)]
enum Error {
    #[error("unsupported chat identity database")]
    Incompatible,
    #[error(transparent)]
    Database(#[from] rusqlite::Error),
    #[error(transparent)]
    Worker(#[from] async_sqlite::Error),
    #[error(transparent)]
    Manifest(#[from] serde_json::Error),
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
pub(super) struct Manifest {
    root: String,
    version: u64,
    devices: Vec<String>,
    signature: String,
}

impl Manifest {
    fn verify(&self, owner: Uuid) -> Reply<Vec<String>> {
        if !(1..=MAX_VERSION).contains(&self.version)
            || self.devices.len() > MAX_DEVICES
            || self.devices.windows(2).any(|pair| pair[0] >= pair[1])
            || self.devices.contains(&self.root)
        {
            return Err("private_identity_invalid");
        }
        let root = decode(&self.root, PUBLIC_KEY_BYTES)?;
        let devices = self
            .devices
            .iter()
            .map(|device| decode(device, PUBLIC_KEY_BYTES))
            .collect::<Reply<Vec<_>>>()?;
        let digest = manifest_digest(owner, self.version, &root, &devices)?;
        let key = EncodedVerifyingKey::<MlDsa87>::try_from(root.as_slice())
            .map_err(|_| "private_identity_invalid")?;
        let encoded = decode(&self.signature, SIGNATURE_BYTES)?;
        let signature = Signature::<MlDsa87>::try_from(encoded.as_slice())
            .map_err(|_| "private_identity_invalid")?;
        VerifyingKey::<MlDsa87>::decode(&key)
            .verify(&digest, &signature)
            .map_err(|_| "private_identity_invalid")?;
        Ok(devices.iter().map(|key| fingerprint(key)).collect())
    }

    fn authorizes(&self, device: &str) -> bool {
        self.devices
            .iter()
            .any(|key| decode(key, PUBLIC_KEY_BYTES).is_ok_and(|key| fingerprint(&key) == device))
    }
}

fn manifest_digest(owner: Uuid, version: u64, root: &[u8], devices: &[Vec<u8>]) -> Reply<[u8; 48]> {
    let mut hash = Sha384::new();
    let version = version.to_be_bytes();
    let fields = [
        b"MIK private v2 manifest".as_slice(),
        owner.as_bytes(),
        &version,
        root,
    ];
    for field in fields.into_iter().chain(devices.iter().map(Vec::as_slice)) {
        let length = u32::try_from(field.len()).map_err(|_| "private_identity_invalid")?;
        hash.update(length.to_be_bytes());
        hash.update(field);
    }
    Ok(hash.finalize().into())
}

fn decode(value: &str, size: usize) -> Reply<Vec<u8>> {
    if value.len() == (size * 4).div_ceil(3)
        && let Ok(bytes) = BASE64.decode(value)
        && bytes.len() == size
    {
        return Ok(bytes);
    }
    Err("private_identity_invalid")
}

fn fingerprint(key: &[u8]) -> String {
    BASE64.encode(Sha384::digest(key))
}

pub(super) struct Directory(Client);

impl Directory {
    pub(super) async fn open(path: &Path) -> io::Result<Self> {
        let database = async {
            let db = ClientBuilder::new()
                .path(path)
                .flags(
                    OpenFlags::SQLITE_OPEN_READ_WRITE
                        | OpenFlags::SQLITE_OPEN_CREATE
                        | OpenFlags::SQLITE_OPEN_NOFOLLOW,
                )
                .open()
                .await
                .map_err(io::Error::other)?;
            db.conn_mut_and_then(|db| {
                open_current(
                    db,
                    SCHEMA,
                    |db| {
                        db.execute_batch(
                            "CREATE TABLE device_manifests (
                                player_uuid TEXT PRIMARY KEY,
                                manifest TEXT NOT NULL
                             ) STRICT, WITHOUT ROWID;",
                        )?;
                        Ok(())
                    },
                    Error::Incompatible,
                )
            })
            .await
            .map_err(io::Error::other)?;
            Ok::<_, io::Error>(Self(db))
        };
        database.await.map_err(|error| {
            io::Error::new(
                error.kind(),
                format!("chat identity database {}: {error}", path.display()),
            )
        })
    }

    pub(super) async fn close(&self) -> io::Result<()> {
        self.0.close().await.map_err(io::Error::other)
    }

    async fn call<T: Send + 'static>(
        &self,
        work: impl FnOnce(&mut rusqlite::Connection) -> Result<Reply<T>, Error> + Send + 'static,
    ) -> Reply<T> {
        self.0.conn_mut_and_then(work).await.map_err(|error| {
            eprintln!("mikd chat identity database: {error}");
            "private_identity_unavailable"
        })?
    }
}

fn read_manifest(db: &rusqlite::Connection, owner: &str) -> Result<Option<Manifest>, Error> {
    let manifest: Option<String> = db
        .query_row(
            "SELECT manifest FROM device_manifests WHERE player_uuid=?1",
            [owner],
            |row| row.get(0),
        )
        .optional()?;
    Ok(manifest.map(|raw| serde_json::from_str(&raw)).transpose()?)
}

impl WebChat {
    pub(super) async fn read_identities(&self, id: &str, owners: Vec<String>) -> Reply<Value> {
        if !uuid(id)
            || !(1..=2).contains(&owners.len())
            || owners.iter().any(|owner| !uuid(owner))
            || (owners.len() == 2 && owners[0] == owners[1])
        {
            return Err("invalid_request");
        }
        let entries = self
            .identities
            .call(move |db| {
                let read = db.transaction()?;
                let mut entries = Vec::with_capacity(owners.len());
                for owner in owners {
                    let manifest = read_manifest(&read, &owner)?;
                    entries.push(json!({"owner":owner, "manifest":manifest}));
                }
                read.commit()?;
                Ok(Ok(entries))
            })
            .await?;
        Ok(json!({"type":"privateIdentityRead","requestId":id,"entries":entries}))
    }

    pub(super) async fn publish_identity(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        id: &str,
        manifest: Manifest,
        reset: bool,
    ) -> Reply<Value> {
        if !uuid(id) {
            return Err("invalid_request");
        }
        if !self.lock_sessions().is_some_and(|mut sessions| {
            request_slot(&mut sessions.identity_writes, &lease.grant.player_uuid, 16)
        }) {
            return Err("chat_busy");
        }
        let lease = Arc::clone(lease);
        let state = session.state.clone();
        let sessions = Arc::clone(&self.sessions);
        self.identities
            .call(move |db| {
                let owner = &lease.grant.player_uuid;
                let Ok(uuid) = Uuid::try_parse(owner) else {
                    return Ok(Err("authorization_expired"));
                };
                let approved = match manifest.verify(uuid) {
                    Ok(approved) => approved,
                    Err(code) => return Ok(Err(code)),
                };
                let tx = db.transaction_with_behavior(TransactionBehavior::Immediate)?;
                let current = read_manifest(&tx, owner)?;
                let at = now();
                if !state.borrow().permits_reply(&lease, at) {
                    return Ok(Err("authorization_expired"));
                }
                if let Err(code) = check_update(
                    current.as_ref(),
                    &manifest,
                    reset,
                    lease.grant.authenticated_at,
                    at,
                ) {
                    return Ok(Err(code));
                }
                tx.execute(
                    "INSERT INTO device_manifests(player_uuid, manifest) VALUES(?1, ?2)
                 ON CONFLICT(player_uuid) DO UPDATE SET manifest=excluded.manifest",
                    params![owner, serde_json::to_string(&manifest)?],
                )?;
                tx.commit()?;
                // Run on the database worker so any subsequent registration observes the same commit,
                // even if the socket that submitted the update disconnects before the result arrives.
                if let Ok(mut sessions) = sessions.lock() {
                    sessions.identity_committed(owner, &approved, reset);
                }
                Ok(Ok(()))
            })
            .await?;
        Ok(json!({"type":"privateIdentityPublished","requestId":id}))
    }

    pub(super) async fn register_private(
        &self,
        session: &Registration<'_>,
        lease: &Arc<Lease>,
        endpoint: String,
        device: String,
    ) -> Reply<Value> {
        if decode(&endpoint, 32).is_err() || decode(&device, 48).is_err() {
            return Err("invalid_endpoint");
        }
        let sessions = Arc::clone(&self.sessions);
        let lease = Arc::clone(lease);
        let socket = session.id.clone();
        self.identities
            .call(move |db| {
                let manifest = read_manifest(db, &lease.grant.player_uuid)?;
                if !manifest.is_some_and(|manifest| manifest.authorizes(&device)) {
                    return Ok(Err("private_device_unapproved"));
                }
                let Ok(mut sessions) = sessions.lock() else {
                    return Ok(Err("chat_busy"));
                };
                Ok(sessions.register_private(&socket, &lease, endpoint, device))
            })
            .await
    }
}

fn check_update(
    current: Option<&Manifest>,
    next: &Manifest,
    reset: bool,
    authenticated_at: i64,
    at: i64,
) -> Reply<()> {
    let version = current.map_or(0, |manifest| manifest.version);
    let changed_root = current.is_some_and(|manifest| manifest.root != next.root);
    if Some(next.version) != version.checked_add(1)
        || reset != changed_root
        || (reset && next.devices.len() != 1)
    {
        return Err("private_identity_conflict");
    }
    if current.is_none() && next.devices.len() != 1 {
        return Err("invalid_request");
    }
    if reset && !(at - RECENT_AUTH_MS + 1..=at + 5000).contains(&authenticated_at) {
        return Err("reauthentication_required");
    }
    Ok(())
}

#[cfg(test)]
pub(super) mod tests {
    use super::*;
    use ml_dsa::{Signer, SigningKey};

    fn public(seed: u8) -> Vec<u8> {
        SigningKey::<MlDsa87>::from_seed(&[seed; 32].into())
            .as_ref()
            .encode()
            .to_vec()
    }

    pub(in crate::domains::chat::web::session) fn device(seed: u8) -> String {
        fingerprint(&public(seed))
    }

    pub(in crate::domains::chat::web::session) fn signed(
        owner: &str,
        version: u64,
        seed: u8,
        devices: &[u8],
    ) -> Manifest {
        let root = SigningKey::<MlDsa87>::from_seed(&[seed; 32].into());
        let key = root.as_ref().encode();
        let mut devices: Vec<_> = devices
            .iter()
            .map(|seed| BASE64.encode(public(*seed)))
            .collect();
        devices.sort_unstable();
        let raw: Vec<_> = devices
            .iter()
            .map(|key| BASE64.decode(key).unwrap())
            .collect();
        let digest = manifest_digest(Uuid::parse_str(owner).unwrap(), version, &key, &raw).unwrap();
        let signature: Signature<MlDsa87> = root.sign(&digest);
        Manifest {
            root: BASE64.encode(key),
            devices,
            signature: BASE64.encode(signature.encode()),
            version,
        }
    }

    #[tokio::test]
    async fn directory_reopens_with_the_committed_manifest() {
        let path = tempfile::tempdir().unwrap();
        let path = path.path().join("identities.sqlite");
        let directory = Directory::open(&path).await.unwrap();
        let owner = Uuid::new_v4().to_string();
        let manifest = signed(&owner, 1, 9, &[1]);
        let content = serde_json::to_string(&manifest).unwrap();
        directory
            .call({
                let owner = owner.clone();
                move |db| {
                    db.execute(
                        "INSERT INTO device_manifests VALUES (?1, ?2)",
                        params![owner, content],
                    )?;
                    Ok(Ok(()))
                }
            })
            .await
            .unwrap();
        directory.close().await.unwrap();
        let directory = Directory::open(&path).await.unwrap();
        let record = directory
            .call(move |db| Ok(Ok(read_manifest(db, &owner)?)))
            .await
            .unwrap()
            .unwrap();
        assert_eq!(record.version, 1);
        assert!(record.authorizes(&device(1)));
    }
}
