use aes_gcm::{
    Aes256Gcm,
    aead::{Aead, KeyInit},
};
use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD as BASE64};
use hpke::{
    Deserializable, Kem, OpModeR, Serializable,
    aead::{AeadCtxR, AesGcm256},
    kdf::HkdfSha384,
    kem::MlKem1024,
    setup_receiver,
};
use ml_dsa::{
    MlDsa87, Seed, SigningKey,
    pkcs8::{DecodePrivateKey, EncodePrivateKey},
};
use sha2::{Digest, Sha384};
use std::{
    fs,
    io::{self, Read, Write},
    os::unix::fs::{OpenOptionsExt, PermissionsExt},
    path::Path,
};
use zeroize::Zeroizing;

pub(super) type Receiver = AeadCtxR<AesGcm256, HkdfSha384, MlKem1024>;
pub(crate) struct Identity(SigningKey<MlDsa87>);

impl Identity {
    pub(crate) fn open(path: &Path) -> io::Result<Self> {
        open_signing_key(path).map(Self).map_err(|error| {
            io::Error::new(
                error.kind(),
                format!("signing key {}: {error}", path.display()),
            )
        })
    }

    pub(crate) fn public_key(&self) -> String {
        BASE64.encode(self.0.as_ref().encode())
    }
}

fn open_signing_key(path: &Path) -> io::Result<SigningKey<MlDsa87>> {
    let read = || {
        let file = fs::OpenOptions::new()
            .read(true)
            .custom_flags(
                (rustix::fs::OFlags::NOFOLLOW | rustix::fs::OFlags::NONBLOCK)
                    .bits()
                    .cast_signed(),
            )
            .open(path)?;
        let metadata = file.metadata()?;
        if !metadata.is_file() || metadata.permissions().mode() & 0o077 != 0 {
            return Err(io::Error::other("web chat signing key must be private"));
        }
        let mut der = Zeroizing::new(Vec::new());
        file.take(1025).read_to_end(&mut der)?;
        SigningKey::<MlDsa87>::from_pkcs8_der(&der).map_err(io::Error::other)
    };
    match read() {
        Err(error) if error.kind() == io::ErrorKind::NotFound => {}
        result => return result,
    }
    let mut seed = Zeroizing::new(Seed::default());
    getrandom::fill(&mut seed[..]).map_err(io::Error::other)?;
    let key = SigningKey::<MlDsa87>::from_seed(&seed);
    let der = key.to_pkcs8_der().map_err(io::Error::other)?;
    let directory = path
        .parent()
        .ok_or_else(|| io::Error::other("missing signing key directory"))?;
    let mut file = tempfile::NamedTempFile::new_in(directory)?;
    file.write_all(der.as_bytes())?;
    file.as_file().sync_all()?;
    match file.persist_noclobber(path) {
        Ok(_) => {
            fs::File::open(directory)?.sync_all()?;
            Ok(key)
        }
        Err(error) if error.error.kind() == io::ErrorKind::AlreadyExists => read(),
        Err(error) => Err(error.error),
    }
}

pub(super) const TAG_SIZE: usize = 16;
const KEM_BYTES: usize = 1568;
pub(super) const PROOF_BYTES: usize = KEM_BYTES + 1 + TAG_SIZE;
pub(super) struct Exchange {
    info: [u8; 48],
    key: <MlKem1024 as Kem>::PrivateKey,
}

impl Exchange {
    pub(super) fn begin(
        identity: &Identity,
        origin: &str,
        opening: &[u8; 64],
    ) -> Result<(Self, Vec<u8>), InvalidKey> {
        // FIPS 203 private-key seed d || z, independently sampled for every connection.
        let mut seed = Zeroizing::new([0u8; 64]);
        getrandom::fill(&mut *seed).map_err(|_| InvalidKey)?;
        let key = <MlKem1024 as Kem>::PrivateKey::from_bytes(&seed[..]).map_err(|_| InvalidKey)?;
        let public = MlKem1024::sk_to_pk(&key).to_bytes();
        let mut transcript = format!(
            "MIK Web Chat\0{}\0{}\0{origin}\0",
            super::VERSION,
            super::PATH
        )
        .into_bytes();
        transcript.extend_from_slice(opening);
        transcript.extend_from_slice(&identity.0.as_ref().encode());
        transcript.extend_from_slice(&public);
        Ok((
            Self {
                info: Sha384::digest(&transcript).into(),
                key,
            },
            public.to_vec(),
        ))
    }

    pub(super) fn accept(
        self,
        identity: &Identity,
        frame: &[u8],
        id: &str,
    ) -> Result<(Established, Vec<u8>), InvalidKey> {
        let (enc, proof) = frame.split_first_chunk::<KEM_BYTES>().ok_or(InvalidKey)?;
        if proof.len() != TAG_SIZE + 1 {
            return Err(InvalidKey);
        }
        let encapsulation =
            <MlKem1024 as Kem>::EncappedKey::from_bytes(enc).map_err(|_| InvalidKey)?;
        let mut incoming = setup_receiver::<AesGcm256, HkdfSha384, MlKem1024>(
            &OpModeR::Base,
            &self.key,
            &encapsulation,
            &self.info,
        )
        .map_err(|_| InvalidKey)?;
        drop(self.key);
        let deflate = match incoming
            .open(proof, &[])
            .map_err(|_| InvalidKey)?
            .as_slice()
        {
            [0] => false,
            [1] => true,
            _ => return Err(InvalidKey),
        };
        let export = |label: &[u8], output: &mut [u8]| {
            incoming
                .export(&[label, &[0], enc].concat(), output)
                .map_err(|_| InvalidKey)
        };
        let mut key = Zeroizing::new([0; 32]);
        let mut nonce = [0; 12];
        let mut binding = Zeroizing::new([0; 48]);
        export(b"response key", &mut key[..])?;
        export(b"response nonce", &mut nonce)?;
        export(b"account binding", &mut binding[..])?;
        let mut outgoing = Sender {
            cipher: Aes256Gcm::new((&*key).into()),
            nonce,
            sequence: 0,
        };
        let id = Zeroizing::new(BASE64.decode(id).map_err(|_| InvalidKey)?);
        let encrypted_id = outgoing.seal(&id)?;
        let finished = [
            b"MIK Web Chat server finished\0".as_slice(),
            &self.info,
            frame,
            &encrypted_id,
        ]
        .concat();
        let signature = identity
            .0
            .expanded_key()
            .sign_randomized(&finished, &[], &mut getrandom::SysRng)
            .map_err(|_| InvalidKey)?;
        let mut reply = signature.encode().to_vec();
        reply.extend_from_slice(&encrypted_id);
        Ok((
            Established {
                channel_binding: BASE64.encode(binding.as_slice()),
                incoming,
                outgoing,
                deflate,
            },
            reply,
        ))
    }
}

pub(super) struct Sender {
    cipher: Aes256Gcm,
    nonce: [u8; 12],
    sequence: u32,
}

impl Sender {
    pub(super) fn seal(&mut self, clear: &[u8]) -> Result<Vec<u8>, InvalidKey> {
        let mut nonce = self.nonce;
        for (byte, counter) in nonce[8..].iter_mut().zip(self.sequence.to_be_bytes()) {
            *byte ^= counter;
        }
        self.sequence = self.sequence.checked_add(1).ok_or(InvalidKey)?;
        self.cipher
            .encrypt(&nonce.into(), clear)
            .map_err(|_| InvalidKey)
    }
}

pub(super) struct Established {
    pub(super) channel_binding: String,
    pub(super) incoming: Receiver,
    pub(super) outgoing: Sender,
    pub(super) deflate: bool,
}

#[derive(Debug, thiserror::Error)]
#[error("invalid web chat key exchange")]
pub(super) struct InvalidKey;

#[cfg(test)]
mod tests {
    use super::*;
    use hpke::{OpModeS, setup_sender_with_rng};
    use rand::{SeedableRng, rngs::StdRng};

    #[test]
    fn signing_identity_survives_reopening() {
        let directory = tempfile::tempdir().unwrap();
        let path = directory.path().join("ml-dsa-87.key");
        let pin = Identity::open(&path).unwrap().public_key();
        assert_eq!(
            fs::metadata(&path).unwrap().permissions().mode() & 0o777,
            0o600
        );
        assert_eq!(BASE64.decode(&pin).unwrap().len(), 2592);
        assert_eq!(Identity::open(&path).unwrap().public_key(), pin);
    }

    #[test]
    fn only_the_client_of_this_exchange_confirms_its_key() {
        let identity = Identity(SigningKey::from_seed(&Seed::default()));
        let mut rng = StdRng::from_seed([17; 32]);
        for wrong_key in [false, true] {
            let (exchange, hello) =
                Exchange::begin(&identity, "https://mcmik.top", &[1; 64]).unwrap();
            assert_eq!(hello.len(), KEM_BYTES);
            let public = <MlKem1024 as Kem>::PublicKey::from_bytes(&hello[..KEM_BYTES]).unwrap();
            let (enc, mut client) = setup_sender_with_rng::<AesGcm256, HkdfSha384, MlKem1024>(
                &OpModeS::Base,
                &public,
                &exchange.info,
                &mut rng,
            )
            .unwrap();
            let mut proof = enc.to_bytes().to_vec();
            let sealed = client.seal(&[1], &[]).unwrap();
            if wrong_key {
                proof[0] ^= 1;
            }
            proof.extend(sealed);
            assert_eq!(
                exchange
                    .accept(&identity, &proof, &BASE64.encode([0; 32]))
                    .is_ok(),
                !wrong_key
            );
        }
    }
}
