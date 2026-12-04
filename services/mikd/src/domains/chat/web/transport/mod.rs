mod active;
mod crypto;
mod framing;
mod history;
mod presence;
mod progress;
mod request;
mod scope;

pub(crate) use crypto::Identity;

use super::{
    admission::WaitingPeers,
    record,
    session::{Registration, State, WebChat},
};
use framing::{FrameLimit, HISTORY, HISTORY_ABORT, Output};
use futures_util::{SinkExt, StreamExt, stream::SplitStream};
use std::{collections::VecDeque, io, net::IpAddr, sync::Arc, time::Duration};
use tokio::{
    net::{TcpListener, TcpStream},
    sync::{OwnedSemaphorePermit, Semaphore, mpsc},
    task::JoinSet,
    time::{Instant, interval, sleep_until, timeout},
};
use tokio_tungstenite::{
    WebSocketStream, accept_hdr_async_with_config,
    tungstenite::{
        Message,
        handshake::server::{ErrorResponse, Request, Response},
        http::{HeaderValue, StatusCode, header},
        protocol::WebSocketConfig,
    },
};
use tokio_util::sync::CancellationToken;
use zeroize::Zeroizing;

type Socket = WebSocketStream<TcpStream>;
type Failure = Box<dyn std::error::Error + Send + Sync>;
type Result<T> = std::result::Result<T, Failure>;
const PATH: &str = "/ws";
const VERSION: &str = "2026-12-04-3";
const ACCEPTS_PER_SECOND: usize = 64;
const IO_TIMEOUT: Duration = Duration::from_secs(5);

pub(super) async fn serve(
    web: Arc<WebChat>,
    listener: TcpListener,
    identity: Identity,
    origin: String,
    stop: CancellationToken,
) -> io::Result<()> {
    let anonymous = Arc::new(Semaphore::new(16));
    let handshake = Arc::new(Handshake {
        origin,
        identity,
        workers: Arc::new(Semaphore::new(4)),
        waiting: WaitingPeers::default(),
    });
    let mut tasks = JoinSet::new();
    let game_changes = web.chat.notify_game_changes(&web.presence_changed);
    let departures = web.announce_departures();
    tokio::pin!(game_changes, departures);
    let mut accepts = VecDeque::<Instant>::with_capacity(ACCEPTS_PER_SECOND);
    let result = loop {
        tokio::select! {
            biased;
            () = stop.cancelled() => break Ok(()),
            () = &mut game_changes => break Err(io::Error::other("game presence observer stopped")),
            () = &mut departures => break Err(io::Error::other("web presence observer stopped")),
            Some(result) = tasks.join_next(), if !tasks.is_empty() => {
                if result.is_err() { eprintln!("mikd web chat connection task stopped unexpectedly"); }
            }
            incoming = async {
                let permit = Arc::clone(&anonymous).acquire_owned().await.map_err(io::Error::other)?;
                if accepts.len() == ACCEPTS_PER_SECOND {
                    sleep_until(accepts[0] + Duration::from_secs(1)).await;
                }
                let (stream, peer) = listener.accept().await?;
                Ok((stream, peer, permit))
            } => {
                let (stream, peer, permit) = match incoming {
                    Ok(value) => value,
                    Err(error) => break Err(error),
                };
                if accepts.len() == ACCEPTS_PER_SECOND { accepts.pop_front(); }
                accepts.push_back(Instant::now());
                let web = web.clone();
                let handshake = Arc::clone(&handshake);
                tasks.spawn(async move {
                    drop(connect(&web, stream, peer.ip(), &handshake, permit).await);
                });
            }
        }
    };
    tasks.shutdown().await;
    result
}

struct Handshake {
    identity: Identity,
    origin: String,
    workers: Arc<Semaphore>,
    waiting: WaitingPeers,
}

impl Handshake {
    async fn compute<T: Send + 'static>(
        self: &Arc<Self>,
        job: impl FnOnce(&Self) -> std::result::Result<T, crypto::InvalidKey> + Send + 'static,
    ) -> Result<T> {
        let permit = Arc::clone(&self.workers).try_acquire_owned()?;
        let handshake = Arc::clone(self);
        Ok(tokio::task::spawn_blocking(move || {
            let _permit = permit;
            job(&handshake)
        })
        .await??)
    }
}

async fn upgrade(stream: TcpStream, mut address: IpAddr, origin: &str) -> Result<(Socket, IpAddr)> {
    stream.set_nodelay(true)?;
    let config = WebSocketConfig::default()
        .read_buffer_size(16 * 1024)
        .write_buffer_size(0)
        .max_write_buffer_size(record::MAX_RESPONSE + 1024)
        .max_message_size(Some(framing::MAX_INPUT))
        .max_frame_size(Some(framing::MAX_INPUT));
    #[expect(
        clippy::result_large_err,
        reason = "the upgrade API takes ownership of error responses"
    )]
    let upgrade = |request: &Request, mut response: Response| {
        let headers = request.headers();
        let single = |name: &str| {
            let mut values = headers.get_all(name).iter();
            values.next().filter(|_| values.next().is_none())
        };
        let reject = |status| {
            let mut response = ErrorResponse::new(None);
            *response.status_mut() = status;
            response
        };
        if request
            .uri()
            .path_and_query()
            .is_none_or(|path| path.as_str() != PATH)
        {
            return Err(reject(StatusCode::NOT_FOUND));
        }
        if single("origin").is_none_or(|value| value != origin)
            || single("x-forwarded-proto").is_none_or(|value| value != "https")
        {
            return Err(reject(StatusCode::FORBIDDEN));
        }
        if single("sec-websocket-protocol").is_none_or(|value| value != VERSION) {
            return Err(reject(StatusCode::BAD_REQUEST));
        }
        if let Some(client) = single("cf-connecting-ip")
            .and_then(|value| value.to_str().ok())
            .and_then(|value| value.parse::<IpAddr>().ok())
        {
            address = client.to_canonical();
        }
        response.headers_mut().insert(
            header::SEC_WEBSOCKET_PROTOCOL,
            HeaderValue::from_static(VERSION),
        );
        Ok(response)
    };
    let socket = accept_hdr_async_with_config(stream, upgrade, Some(config)).await?;
    Ok((socket, address))
}

async fn connect(
    web: &WebChat,
    stream: TcpStream,
    address: IpAddr,
    handshake: &Arc<Handshake>,
    anonymous: OwnedSemaphorePermit,
) -> Result<()> {
    // One deadline covers the entire anonymous phase, including a slow HTTP upgrade.
    let (mut socket, opening, mut session) = timeout(Duration::from_secs(4), async {
        let (mut socket, address) = upgrade(stream, address, &handshake.origin).await?;
        let _waiting = handshake.waiting.enter(address).ok_or_else(invalid)?;
        let Some(Message::Binary(frame)) = socket.next().await.transpose()? else {
            return Err(invalid());
        };
        let opening: [u8; 64] = frame.as_ref().try_into().map_err(|_| invalid())?;
        let (ticket, _) = opening.split_first_chunk::<32>().ok_or_else(invalid)?;
        let session = web.admit(address, ticket).ok_or_else(invalid)?;
        Ok((socket, opening, session))
    })
    .await??;
    drop(anonymous);
    let mut authority = session.state.clone();
    let crypto = tokio::select! {
        biased;
        _ = authority.wait_for(|state| matches!(state, State::Closed(_))) => return Err(invalid()),
        result = timeout(Duration::from_secs(15), authorize(&mut socket, handshake, opening, &mut session)) => result??,
    };
    web.confirm(&session.id);
    let (writer, reader) = socket.split();
    let stop = CancellationToken::new();
    let output = Output::new(writer, crypto.outgoing, crypto.deflate, stop.clone());
    let control = output.clone();
    let progress = progress::Progress::default();
    let (live_tx, live_rx) = mpsc::channel(8);
    let (history_tx, history_rx) = mpsc::channel(4);
    let result = tokio::select! {
        biased;
        () = stop.cancelled() => return Err(invalid()),
        result = receive(reader, crypto.incoming, &control, live_tx, history_tx) => result,
        result = active::live(web, &session, &output, live_rx, &progress) => result,
        result = history::serve(web, &session, &control, history_rx, &progress) => result,
        result = heartbeat(&control) => result,
        () = tokio::time::sleep(Duration::from_mins(30)) => Ok(()),
    };
    if !stop.is_cancelled() {
        drop(control.control(Message::Close(None)).await);
    }
    result
}

async fn authorize(
    socket: &mut Socket,
    handshake: &Arc<Handshake>,
    opening: [u8; 64],
    session: &mut Registration<'_>,
) -> Result<crypto::Established> {
    let (exchange, hello) = handshake
        .compute(move |h| crypto::Exchange::begin(&h.identity, &h.origin, &opening))
        .await?;
    socket.send(Message::binary(hello)).await?;
    let Some(Message::Binary(proof)) = socket.next().await.transpose()? else {
        return Err(invalid());
    };
    if proof.len() != crypto::PROOF_BYTES {
        return Err(invalid());
    }
    let id = session.id.clone();
    let (established, reply) = handshake
        .compute(move |h| exchange.accept(&h.identity, &proof, &id))
        .await?;
    session
        .bind(&established.channel_binding)
        .ok_or_else(invalid)?;
    // Publish the encrypted ID only after the grant endpoint can verify its binding.
    socket.send(Message::binary(reply)).await?;
    let lease = loop {
        let state = session.state.borrow_and_update().clone();
        match state {
            State::Authorized(lease) => break lease,
            State::Closed(_) => return Err(invalid()),
            State::Awaiting => {}
        }
        tokio::select! {
            state = session.state.changed() => state?,
            _ = socket.next() => return Err(invalid()),
        }
    };
    if !session
        .state
        .borrow()
        .permits_reply(&lease, crate::domains::chat::now())
    {
        return Err(invalid());
    }
    Ok(established)
}

async fn receive(
    mut reader: SplitStream<Socket>,
    mut incoming: crypto::Receiver,
    output: &Output,
    live: mpsc::Sender<Zeroizing<Vec<u8>>>,
    history: mpsc::Sender<history::Action>,
) -> Result<()> {
    let mut limit = FrameLimit::default();
    let mut last_exchange = 0;
    let mut received = 0;
    loop {
        match timeout(Duration::from_secs(55), reader.next())
            .await?
            .transpose()?
        {
            Some(Message::Binary(frame)) => {
                limit.admit()?;
                if received >= framing::MAX_RECORDS {
                    return Ok(());
                }
                received += 1;
                let clear = Zeroizing::new(incoming.open(&frame, &[])?);
                match clear.split_first() {
                    Some((0 | 1, _)) => live.try_send(clear).map_err(|_| invalid())?,
                    Some((&kind @ (HISTORY | HISTORY_ABORT), body)) => {
                        let (id, body) = body.split_first_chunk::<4>().ok_or_else(invalid)?;
                        let id = u32::from_be_bytes(*id);
                        let action = match kind {
                            HISTORY if id > last_exchange && !body.is_empty() => {
                                last_exchange = id;
                                let mut request =
                                    Zeroizing::new(Vec::with_capacity(body.len() + 1));
                                request.push(record::APPLICATION);
                                request.extend_from_slice(body);
                                history::Action::Read(id, request)
                            }
                            HISTORY_ABORT if id > 0 && id <= last_exchange && body.is_empty() => {
                                history::Action::Cancel(id)
                            }
                            _ => return Err(invalid()),
                        };
                        history.try_send(action).map_err(|_| invalid())?;
                    }
                    _ => return Err(invalid()),
                }
            }
            Some(Message::Ping(_)) => {
                limit.admit()?;
                output.flush().await?;
            }
            Some(Message::Pong(_)) => limit.admit()?,
            None | Some(Message::Close(_)) => return Ok(()),
            _ => return Err(invalid()),
        }
    }
}

async fn heartbeat(output: &Output) -> Result<()> {
    let mut ticks = interval(Duration::from_secs(20));
    ticks.tick().await;
    loop {
        ticks.tick().await;
        output.control(Message::Ping(Vec::new().into())).await?;
    }
}

fn invalid() -> Failure {
    io::Error::new(io::ErrorKind::InvalidData, "invalid web chat record").into()
}
