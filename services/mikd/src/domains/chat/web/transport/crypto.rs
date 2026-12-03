use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD as BASE64};
use hpke::{
    Deserializable, Kem, OpModeR, OpModeS, PskBundle, Serializable,
    aead::{AeadCtxR, AeadCtxS, AesGcm256},
    kdf::HkdfSha256,
    kem::DhP256HkdfSha256,
    setup_receiver, setup_sender_with_rng,
};
use ml_dsa::{
    MlDsa65, Seed, SigningKey,
    pkcs8::{DecodePrivateKey, EncodePrivateKey},
};
use ml_kem::{Ciphertext, Decapsulate, DecapsulationKey, Kem as MlKem, KeyExport, MlKem768};
use p256::{
    ecdsa::{Signature as P256Signature, SigningKey as P256SigningKey, signature::Signer},
    elliptic_curve::Generate,
};
use rand::{SeedableRng, rngs::StdRng};
use serde_json::{Value, json};
use std::{
    fs,
    io::{self, Read, Write},
    os::unix::fs::{OpenOptionsExt, PermissionsExt},
    path::Path,
};
use zeroize::Zeroizing;

type Suite = DhP256HkdfSha256;
pub(super) type Sender = AeadCtxS<AesGcm256, HkdfSha256, Suite>;
pub(super) type Receiver = AeadCtxR<AesGcm256, HkdfSha256, Suite>;
pub(crate) struct Identity {
    p256: P256SigningKey,
    ml_dsa: SigningKey<MlDsa65>,
}

impl Identity {
    pub(crate) fn open(p256_path: &Path, ml_dsa_path: &Path) -> io::Result<Self> {
        let describe = |path: &Path, error: io::Error| {
            io::Error::new(
                error.kind(),
                format!("signing key {}: {error}", path.display()),
            )
        };
        let p256 = open_signing_key(p256_path, || {
            Ok(P256SigningKey::generate_from_rng(
                &mut rng().map_err(io::Error::other)?,
            ))
        })
        .map_err(|error| describe(p256_path, error))?;
        let ml_dsa = open_signing_key(ml_dsa_path, || {
            let mut seed = Zeroizing::new(Seed::default());
            getrandom::fill(&mut seed[..]).map_err(io::Error::other)?;
            Ok(SigningKey::from_seed(&seed))
        })
        .map_err(|error| describe(ml_dsa_path, error))?;
        Ok(Self { p256, ml_dsa })
    }

    pub(crate) fn public_key(&self) -> String {
        let p256 = self.p256.verifying_key().to_sec1_point(false);
        let mut public = p256.as_bytes().to_vec();
        public.extend(self.ml_dsa.as_ref().encode());
        BASE64.encode(public)
    }
}

fn open_signing_key<K: DecodePrivateKey + EncodePrivateKey>(
    path: &Path,
    generate: impl FnOnce() -> io::Result<K>,
) -> io::Result<K> {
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
        K::from_pkcs8_der(&der).map_err(io::Error::other)
    };
    match read() {
        Err(error) if error.kind() == io::ErrorKind::NotFound => {}
        result => return result,
    }
    let key = generate()?;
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

fn rng() -> Result<StdRng, InvalidKey> {
    let mut seed = Zeroizing::new([0; 32]);
    getrandom::fill(&mut *seed).map_err(|_| InvalidKey)?;
    Ok(StdRng::from_seed(*seed))
}

pub(super) const TAG_SIZE: usize = 16;
const PUBLIC_KEY_SIZE: usize = 65;
const ML_KEM_CIPHERTEXT_SIZE: usize = 1088;

pub(super) struct Exchange {
    context: String,
    keys: (<Suite as Kem>::PrivateKey, <Suite as Kem>::PublicKey),
    ml_kem_key: DecapsulationKey<MlKem768>,
}

impl Exchange {
    pub(super) fn begin(identity: &Identity, origin: &str) -> Result<(Self, Value), InvalidKey> {
        let mut rng = rng()?;
        let keys = Suite::gen_keypair_with_rng(&mut rng);
        let (ml_kem_key, encapsulation_key) = MlKem768::generate_keypair_from_rng(&mut rng);
        let public = BASE64.encode(keys.1.to_bytes());
        let ml_kem_public = BASE64.encode(encapsulation_key.to_bytes());
        let context = format!(
            "{}\0{}\0{origin}\0{public}\0{ml_kem_public}",
            super::VERSION,
            super::PATH
        );
        let p256_signature: P256Signature = identity
            .p256
            .try_sign(context.as_bytes())
            .map_err(|_| InvalidKey)?;
        let ml_dsa_signature = identity
            .ml_dsa
            .expanded_key()
            .sign_randomized(context.as_bytes(), &[], &mut rng)
            .map_err(|_| InvalidKey)?;
        let hello = json!({
            "type":"hello", "serverKey":public, "mlKemKey":ml_kem_public,
            "p256Signature":BASE64.encode(p256_signature.to_bytes()),
            "mlDsaSignature":BASE64.encode(ml_dsa_signature.encode())
        });
        Ok((
            Self {
                context,
                keys,
                ml_kem_key,
            },
            hello,
        ))
    }

    pub(super) fn accept(
        self,
        frame: &[u8],
        id: &str,
    ) -> Result<(Established, Vec<u8>), InvalidKey> {
        let (public, rest) = frame
            .split_first_chunk::<PUBLIC_KEY_SIZE>()
            .ok_or(InvalidKey)?;
        let (enc, rest) = rest
            .split_first_chunk::<PUBLIC_KEY_SIZE>()
            .ok_or(InvalidKey)?;
        let (ciphertext, proof) = rest
            .split_first_chunk::<ML_KEM_CIPHERTEXT_SIZE>()
            .ok_or(InvalidKey)?;
        if proof.len() != TAG_SIZE + 1 {
            return Err(InvalidKey);
        }
        let peer = <Suite as Kem>::PublicKey::from_bytes(public).map_err(|_| InvalidKey)?;
        let enc = <Suite as Kem>::EncappedKey::from_bytes(enc).map_err(|_| InvalidKey)?;
        let encapsulated = Ciphertext::<MlKem768>::from(*ciphertext);
        let shared = Zeroizing::new(self.ml_kem_key.decapsulate(&encapsulated));
        drop(self.ml_kem_key);
        // Both directions mix the ML-KEM secret into the RFC 9180 AuthPSK key schedule.
        let psk = PskBundle::new(&shared[..], ciphertext).map_err(|_| InvalidKey)?;
        let mut incoming = setup_receiver::<AesGcm256, HkdfSha256, Suite>(
            &OpModeR::AuthPsk(peer.clone(), psk),
            &self.keys.0,
            &enc,
            format!("{}\0client", self.context).as_bytes(),
        )
        .map_err(|_| InvalidKey)?;
        let proof = incoming.open(proof, &[]).map_err(|_| InvalidKey)?;
        let deflate = match proof.as_slice() {
            [0] => false,
            [1] => true,
            _ => return Err(InvalidKey),
        };
        let (enc, mut outgoing) = setup_sender_with_rng::<AesGcm256, HkdfSha256, Suite>(
            &OpModeS::AuthPsk(self.keys, psk),
            &peer,
            format!("{}\0server", self.context).as_bytes(),
            &mut rng()?,
        )
        .map_err(|_| InvalidKey)?;
        let mut reply = enc.to_bytes().to_vec();
        reply.extend(outgoing.seal(id.as_bytes(), &[]).map_err(|_| InvalidKey)?);
        Ok((
            Established {
                client_key: BASE64.encode(public),
                incoming,
                outgoing,
                deflate,
            },
            reply,
        ))
    }
}

pub(super) struct Established {
    pub(super) client_key: String,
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
    use ml_kem::Encapsulate;

    #[test]
    fn signing_identity_survives_reopening() {
        let directory = tempfile::tempdir().unwrap();
        let p256 = directory.path().join("p256.key");
        let ml_dsa = directory.path().join("ml-dsa.key");
        let first = Identity::open(&p256, &ml_dsa).unwrap().public_key();
        for path in [&p256, &ml_dsa] {
            assert_eq!(
                fs::metadata(path).unwrap().permissions().mode() & 0o777,
                0o600
            );
        }
        assert_eq!(Identity::open(&p256, &ml_dsa).unwrap().public_key(), first);
    }

    #[test]
    fn client_proof_requires_the_ml_kem_secret_with_valid_p256() {
        let mut rng = rng().unwrap();
        let identity = Identity {
            p256: P256SigningKey::generate_from_rng(&mut rng),
            ml_dsa: SigningKey::from_seed(&Seed::default()),
        };

        for valid_secret in [true, false] {
            let (exchange, _) = Exchange::begin(&identity, "https://mcmik.top").unwrap();
            let client = Suite::gen_keypair_with_rng(&mut rng);
            let (ciphertext, mut shared) = exchange
                .ml_kem_key
                .encapsulation_key()
                .encapsulate_with_rng(&mut rng);
            if !valid_secret {
                shared[0] ^= 1;
            }
            let psk = PskBundle::new(&shared[..], &ciphertext[..]).unwrap();
            let mut frame = client.1.to_bytes().to_vec();
            let (enc, mut outgoing) = setup_sender_with_rng::<AesGcm256, HkdfSha256, Suite>(
                &OpModeS::AuthPsk(client, psk),
                &exchange.keys.1,
                format!("{}\0client", exchange.context).as_bytes(),
                &mut rng,
            )
            .unwrap();
            frame.extend(enc.to_bytes());
            frame.extend(ciphertext);
            frame.extend(outgoing.seal(&[0], &[]).unwrap());

            assert_eq!(
                exchange.accept(&frame, &"a".repeat(32)).is_ok(),
                valid_secret
            );
        }
    }
}
