import { browserChatEnvironment, ChatSession } from 'mikweb-chat/chat-session';
import { ChatTransport } from 'mikweb-chat/chat-transport';
import { PrivateSession } from 'mikweb-chat/chat-private-session';
import { encode } from 'mikweb-chat/chat-keys';
import { loadChatPqc } from 'mikweb-chat/pqc-runtime';

const assert = {
  ok(value, message) { if (!value) throw Error(message ?? 'Expected a truthy value'); },
  equal(actual, expected, message) {
    if (!Object.is(actual, expected)) throw Error(message ?? `Expected ${expected}, got ${actual}`);
  },
  deepEqual(actual, expected, message) { this.equal(JSON.stringify(actual), JSON.stringify(expected), message); },
};

const {publicKey, version, uncompressed} = globalThis.interop;
const writes = [];
let historyGate;
let historyRead;
const encrypt = SubtleCrypto.prototype.encrypt;
SubtleCrypto.prototype.encrypt = function(algorithm, key, bytes) {
  if (algorithm.name === 'AES-GCM' && bytes.byteLength > 1) {
    const [kind] = new Uint8Array(bytes.buffer ?? bytes, bytes.byteOffset ?? 0, bytes.byteLength);
    writes.push({lane: kind === 2 ? 1 : 0, kind});
  }
  return encrypt.call(this, algorithm, key, bytes);
};
const compressedEvents = [];
if (uncompressed) {
  globalThis.DecompressionStream = undefined;
  const readHistory = ChatTransport.prototype.history;
  ChatTransport.prototype.history = async function(request, signal, receive) {
    const pause = historyGate;
    if (!pause) return readHistory.call(this, request, signal, receive);
    const records = [];
    await readHistory.call(this, request, signal, (record) => {
      records.push(record);
      historyRead();
    });
    await pause;
    for (const record of records) receive(record);
  };
} else {
  const NativeDecompressionStream = globalThis.DecompressionStream;
  globalThis.DecompressionStream = class extends NativeDecompressionStream {
    get readable() {
      const decoder = new TextDecoder('utf-8', { fatal: true });
      let json = '';
      return super.readable.pipeThrough(new TransformStream({
        transform(chunk, controller) {
          json += decoder.decode(chunk, { stream: true });
          controller.enqueue(chunk);
        },
        async flush() {
          const event = JSON.parse(json + decoder.decode());
          compressedEvents.push(event);
          if (event.type === 'history' && historyGate) {
            historyRead();
            await historyGate;
          }
        },
      }));
    }
  };
}
const OWNER = '11111111-1111-4111-8111-111111111111';
const WRITER = '22222222-2222-4222-8222-222222222222';
const OTHER = '33333333-3333-4333-8333-333333333333';

function transportFor(player) {
  return new ChatTransport(async () => ({ ok: true, ...await globalThis.issueChatTicket(player) }), publicKey);
}

async function rawRequest(playerUuid, request, matches) {
  const transport = transportFor(playerUuid);
  const reply = Promise.withResolvers();
  const timeout = setTimeout(() => reply.reject(Error('Missing raw ' + request.type + ' reply')), 5000);
  transport.onclose = () => reply.reject(Error('Raw transport closed before ' + request.type + ' reply'));
  transport.onmessage = event => {
    if (event.type === 'hello') {
      console.log('AUTHORIZE ' + JSON.stringify({
        connectionId: event.connectionId, channelBinding: transport.channelBinding, playerUuid,
      }));
    } else if (event.type === 'authorized') {
      transport.confirmAuthorization();
      if (request.type === 'history') {
        const records = [];
        void transport.history(request, AbortSignal.timeout(5000), event => records.push(event))
          .then(() => reply.resolve(records), reply.reject);
      } else transport.send(request);
    } else if (matches(event)) {
      reply.resolve(event);
    } else if (event.type === 'error') {
      reply.reject(Error(JSON.stringify(event)));
    }
  };
  try {
    return await reply.promise;
  } finally {
    clearTimeout(timeout);
    transport.close();
  }
}

function browser(playerUuid, holdAuthorization) {
  let ready;
  let reject;
  const online = new Promise((resolve, fail) => {
    ready = resolve;
    reject = fail;
  });
  const events = [];
  const sendSteps = [];
  const receiptTimes = new Map();
  const jsonBytes = new TextEncoder();
  let privateUplink = 0;
  const environment = browserChatEnvironment(playerUuid[0].repeat(64));
  let transport;
  let registeredEndpoints = 0;
  const session = new ChatSession(
    playerUuid,
    {
      onConnection: (state) => {
        if (state.status === 'online') ready();
        else if (state.status === 'error') reject(new Error(JSON.stringify(state)));
      },
      onEvent: event => {
        events.push(event);
        if (event.type === 'privateReceipt') receiptTimes.set(event.requestId, performance.now());
      },
      onPrivateSendStep: (requestId, step) => sendSteps.push({ requestId, step }),
      onDisconnect: () => reject(new Error('Integration connection closed')),
      onRefreshAccount: () => {},
      onDeliveryTimeout: () => {},
    },
    {
      ...environment,
      createTransport: () => (transport = transportFor(playerUuid)),
      async authorize(...args) {
        const result = await environment.authorize(...args);
        if (holdAuthorization) await holdAuthorization;
        return result;
      },
      async privateSession(player, wire, emit) {
        const endpoint = await PrivateSession.open(player, (request, written, guard) => {
          privateUplink += jsonBytes.encode(JSON.stringify(request)).length;
          wire(request, written, guard);
        }, emit);
        const receive = endpoint.receive.bind(endpoint);
        endpoint.receive = event => {
          const handled = receive(event);
          if (event.type === 'privateReady') registeredEndpoints++;
          return handled;
        };
        return endpoint;
      },
    },
  );
  return { session, online, events, sendSteps, receiptTimes,
    get transport() { return transport; },
    get privateUplink() { return privateUplink; },
    get registeredEndpoints() { return registeredEndpoints; },
  };
}
const http = Promise.withResolvers();
const owner = browser(OWNER, http.promise);
const { session, online, events } = owner;
try {
  for (const [path, protocol] of [
    ['/chat', version],
    ['/ws', 'unsupported'],
    ['/ws', [version, 'unsupported']],
    ['/ws', undefined],
  ]) {
    const wrong = new WebSocket('wss://chat.mcmik.top' + path, protocol);
    const rejected = await new Promise(resolve => {
      wrong.onopen = () => resolve(false);
      wrong.onerror = () => resolve(true);
    });
    wrong.close();
    assert.ok(rejected, 'Unsupported WebSocket upgrade was accepted');
  }
  // Invalid tickets receive no KEM key; a bad encrypted proof receives no signature.
  async function rejectedOpening(opening, expectKey) {
    const seen = [];
    const socket = new WebSocket('wss://chat.mcmik.top/ws', version);
    socket.binaryType = 'arraybuffer';
    await new Promise((resolve, reject) => {
      socket.onopen = () => socket.send(opening);
      socket.onmessage = ({ data }) => {
        seen.push(data.byteLength);
        if (seen.length === 1 && expectKey) socket.send(new Uint8Array(1585));
        else { socket.close(); reject(Error('Unexpected response to invalid admission or proof')); }
      };
      socket.onclose = resolve;
    });
    assert.deepEqual(seen, expectKey ? [1568] : []);
  }
  await rejectedOpening(new Uint8Array(64), false);
  const {ticket} = await globalThis.issueChatTicket(OWNER);
  const opening = crypto.getRandomValues(new Uint8Array(64));
  opening.set(Uint8Array.from(atob(ticket.replaceAll('-', '+').replaceAll('_', '/')), c => c.charCodeAt(0)));
  await rejectedOpening(opening, true);
  await rejectedOpening(opening, false);
  // A wrong binding cannot authorize a socket or consume the legitimate pending grant.
  const pending = transportFor(OWNER);
  try {
    await new Promise((resolve, reject) => {
      pending.onclose = () => reject(Error('Pending connection closed'));
      pending.onmessage = event => {
        if (event.type === 'hello') {
          const grant = {connectionId: event.connectionId, playerUuid: OWNER};
          console.log('AUTHORIZE ' + JSON.stringify({...grant, channelBinding: 'X'.repeat(64), expectedStatus: 409}));
          console.log('AUTHORIZE ' + JSON.stringify({...grant, playerUuid: WRITER, channelBinding: pending.channelBinding, expectedStatus: 409}));
          console.log('AUTHORIZE ' + JSON.stringify({...grant, channelBinding: pending.channelBinding}));
        } else if (event.type === 'authorized') resolve();
      };
    });
  } finally {
    pending.close();
  }
  session.retry();
  const grant = Promise.withResolvers();
  const receive = owner.transport.onmessage;
  owner.transport.onmessage = event => {
    receive(event);
    if (event.type === 'authorized') grant.resolve();
  };
  await Promise.race([grant.promise, online.then(() => { throw Error('Online before both grants'); })]);
  assert.equal(session.hasHistory, false);
  assert.equal(session.send({ channel: 'public' }, 'early').ok, false);
  assert.deepEqual(events, []);
  const historyError = await session.readHistory({ channel: 'public' }).then(() => '', error => error.message);
  assert.equal(historyError, 'history_unavailable');
  http.resolve();
  await online;
  const historyPages = () => compressedEvents.filter(event => event.type === 'history');
  let page;
  const messages = new Map();
  let requests = 0;
  do {
    page = await session.readHistory({
      channel: 'public',
      ...(page?.nextPage ? { page: page.nextPage } : {}),
    });
    requests++;
    if (page.nextPage) assert.equal(page.checkpoint, undefined);
    for (const message of page.messages) messages.set(message.id, message);
  } while (page.nextPage);
  assert.ok(requests >= 2);
  assert.equal(page.aligned, true, 'This connection received the entire page chain');
  const compressedPages = historyPages().length;
  if (uncompressed) assert.equal(compressedPages, 0);
  else assert.ok(compressedPages > 0, 'Expected at least one compressed public history page');

  const history = [...messages.values()];
  const posts = history.filter((message) => message.kind === 'user');
  assert.equal(posts.length, 271);
  assert.equal(posts.every(message => message.sender.id === message.sender.playerUuid
    && message.sender.name === message.sender.playerName), true);
  if (!uncompressed) {
    const wireMessages = historyPages().flatMap(event => event.messages);
    assert.ok(wireMessages.every(message => !('channel' in message)));
    const userMessages = wireMessages.filter(message => message.kind === 'user');
    assert.ok(userMessages.every(message => !('mentioned' in message)));
    const senders = userMessages.map(message => message.sender);
    assert.ok(senders.length > 0);
    assert.ok(senders.every(sender => sender.playerUuid && sender.playerName && !('id' in sender) && !('name' in sender)));
    const notice = wireMessages.find(message => message.kind === 'server');
    assert.equal(notice.content, 'gameJoined');
    assert.equal(notice.countsAsUnread, undefined);
  }
  assert.equal(posts.filter((message) => message.order && message.content[0].text.includes('跨端历史')).length, 270);
  const wiki = posts.find((message) => message.content[0].text === 'Minecraft Wiki: 钻石');
  assert.equal(wiki?.content[0].href, 'https://zh.minecraft.wiki/w/%E9%92%BB%E7%9F%B3');
  const notices = history.filter((message) => message.kind === 'server');
  assert.equal(notices.length, 1);
  assert.equal(notices[0].subject.name, 'Writer');
  assert.equal(notices[0].countsAsUnread, false);
  assert.equal(notices[0].content.template, 'gameJoined');
  assert.equal(notices[0].content.values.name, notices[0].subject.name);
  const delta = await session.readHistory({ channel: 'public', since: page.checkpoint });
  assert.equal(delta.messages.length, 0);
  assert.equal(delta.checkpoint, page.checkpoint);
  const privateHistoryError = await session.readHistory({channel: 'private'}).then(() => '', error => error.message);
  assert.equal(privateHistoryError, 'invalid_request');
  const deniedHistory = await rawRequest(OWNER, {type:'history', requestId:crypto.randomUUID(), channel:'private'}, () => false);
  assert.equal(deniedHistory[0].type, 'error');
  assert.equal(deniedHistory[0].error, 'invalid_request');
  console.log('ADD_PEER');
  const isOther = player => player.name === 'Other';
  const hasOther = event => event.type === 'presence' && event.players.some(isOther);
  const rosterDeadline = Date.now() + 5000;
  while (!events.some(hasOther) && Date.now() < rosterDeadline) {
    await new Promise(resolve => setTimeout(resolve, 5));
  }
  assert.ok(events.some(hasOther), 'Updated roster did not reach the browser');
  assert.equal(compressedEvents.some(event => hasOther(event) ||
    (event.type === 'presenceDelta' && event.upsert.some(({player}) => isOther(player)))), !uncompressed);
  const beforeSend = writes.length;
  const text = '跨端发送 🌍 minecraft.wiki/w/Diamond help@example.org @ Writer' + ' 好'.repeat(64);
  const sent = session.send({ channel: 'public' }, text);
  assert.equal(sent.ok, true);
  const deadline = Date.now() + 5000;
  // The durable receipt and live echo are independent events.
  let echo;
  let accepted;
  let checkpoint;
  while (Date.now() < deadline) {
    echo ??= events.find(
      (event) => event.type === 'message' && event.message.requestId === sent.requestId,
    );
    accepted ??= events.find(
      (event) => event.type === 'accepted' && event.requestId === sent.requestId,
    );
    checkpoint ??= events.find(event => event.type === 'checkpoint' && event.channel === 'public' && event.from === delta.checkpoint);
    if (echo && accepted) break;
    await new Promise((resolve) => setTimeout(resolve, 5));
  }
  assert.equal(writes.length - beforeSend, 1);
  assert.deepEqual(writes.at(-1), {lane: 0, kind: uncompressed ? 0 : 1});
  assert.equal(compressedEvents.some(event => event.type === 'message' && event.message.requestId === sent.requestId), !uncompressed);
  assert.ok(accepted, 'Missing encrypted acknowledgement');
  assert.ok(echo, 'Missing encrypted live echo');
  assert.equal(echo.message.id, accepted.messageId);
  assert.equal(echo.message.content.map((part) => part.text).join(''), '跨端发送 🌍 Minecraft Wiki: Diamond Email: help@example.org @ Writer' + ' 好'.repeat(64));
  assert.equal(echo.message.content[1].href, 'https://minecraft.wiki/w/Diamond');
  assert.equal(echo.message.content[3].href, 'mailto:help@example.org');
  assert.equal(echo.message.content.find(part => part.text === '@ Writer').mention, true);
  assert.equal(echo.message.mentioned, false, 'Do not notify the sender');
  // A checkpoint is coalesced for up to five seconds. Time it separately from message delivery.
  const progressDeadline = Date.now() + 6500;
  while (!checkpoint && Date.now() < progressDeadline) {
    checkpoint = events.find(event => event.type === 'checkpoint' && event.channel === 'public' && event.from === delta.checkpoint);
    if (!checkpoint) await new Promise(resolve => setTimeout(resolve, 10));
  }
  const progressEvents = events.filter(event => event.type === 'checkpoint').map(event =>
    ({ channel: event.channel, matchesStart: event.from === delta.checkpoint }));
  assert.ok(checkpoint, 'Missing progress after encrypted live delivery: ' + JSON.stringify(progressEvents));
  assert.ok(events.indexOf(echo) < events.indexOf(checkpoint));
  const resumed = await session.readHistory({ channel: 'public', since: checkpoint.to });
  assert.equal(resumed.reset, false);
  assert.deepEqual(resumed.messages, []);
  const newPublic = await session.readHistory({channel: 'public', since: page.checkpoint});
  assert.ok(newPublic.messages.some(message => message.id === echo.message.id));
  // Interrupt one page chain by starting another on the same channel.
  let stale = await session.readHistory({ channel: 'public' });
  const other = await session.readHistory({ channel: 'public' });
  assert.ok(stale.nextPage && other.nextPage && stale.nextPage !== other.nextPage);
  while (stale.nextPage) stale = await session.readHistory({ channel: 'public', page: stale.nextPage });
  assert.equal(stale.aligned, undefined);
  const caughtUp = await session.readHistory({ channel: 'public', since: stale.checkpoint });
  assert.equal(caughtUp.checkpoint, stale.checkpoint);
  assert.ok(session.hasHistory);
  // Leave the public pagination burst before issuing private requests with the same read allowance.
  await new Promise(resolve => setTimeout(resolve, 1050));
  const target = {channel:'private', targetUuid:WRITER, name:'Writer'};
  const writerSession = events.findLast(e => e.type === 'presence').players.find(p => p.playerUuid === WRITER).gameSession;
  const consent = { sessions: { sender: '', target: writerSession } };
  const requestId = crypto.randomUUID();
  const readable = session.send(target, '仅实时投递', requestId, consent);
  assert.ok(readable.ok);
  const copyDeadline = Date.now() + 5000;
  while (!events.some(e => e.type === 'message' && e.message.requestId === requestId) && Date.now() < copyDeadline)
    await new Promise(resolve => setTimeout(resolve, 10));
  const copy = events.find(e => e.type === 'message' && e.message.requestId === requestId)?.message;
  assert.deepEqual(copy?.content, [{text:'仅实时投递'}], JSON.stringify(
    { events: events.filter(event => event.type === 'error' || event.requestId === requestId),
      steps: owner.sendSteps.filter(item => item.requestId === requestId) },
  ));
  assert.ok(!copy.encrypted);
  const lookup = { type: 'receipts', requestIds: [requestId, crypto.randomUUID()] };
  for (const player of [WRITER, OTHER]) {
    const result = await rawRequest(player, lookup, event => event.type === 'receipts');
    assert.deepEqual(result.items, []);
  }
  const waitFor = async (condition, description) => {
    const deadline = Date.now() + 8000;
    while (!condition() && Date.now() < deadline) await new Promise(resolve => setTimeout(resolve, 15));
    assert.ok(condition(), typeof description === 'function' ? description() : description);
  };
  const staff = [browser(WRITER), browser(OTHER)];
  try {
    const secret = '只有两个玩家的网页会话能读到 🌙';
    await waitFor(() => events.findLast(e => e.type === 'presence')?.players
      .some(p => p.playerUuid === WRITER && p.gameSession && !p.webConnections), 'Recipient is only online in game');
    const absent = crypto.randomUUID();
    assert.ok(session.send(target, secret, absent).ok);
    await waitFor(() => events.some(e => e.type === 'error' && e.requestId === absent &&
      e.error === 'private_web_offline'), 'An encrypted-only send to a game-only peer must fail');
    for (const client of staff) client.session.retry();
    await Promise.all(staff.map(client => client.online));
    await waitFor(() => owner.registeredEndpoints > 0 && staff[0].registeredEndpoints > 0 &&
      events.findLast(e => e.type === 'presence')?.players
        .some(p => p.playerUuid === WRITER && p.webConnections > 0), 'Both authorized web endpoints registered');
    const encrypted = (stream, request) => stream.find(e => e.type === 'message' && e.message.encrypted &&
      e.message.id === 'private:' + OWNER + ':' + request)?.message;
    const coldStart = performance.now();
    const coldUplink = owner.privateUplink;
    const sent = session.send(target, secret);
    assert.ok(sent.ok);
    await waitFor(() => encrypted(events, sent.requestId) && encrypted(staff[0].events, sent.requestId),
      () => 'Both browsers must decrypt the explicitly sent message: ' + JSON.stringify(
        [events, staff[0].events].map(stream => stream.filter(e => e.type === 'error' || e.requestId === sent.requestId)),
      ));
    const recipientMessage = encrypted(staff[0].events, sent.requestId);
    assert.deepEqual(recipientMessage.content, [{ text: secret }]);
    assert.deepEqual(encrypted(events, sent.requestId).content, recipientMessage.content);
    await waitFor(() => events.some(e => e.type === 'accepted' && e.requestId === sent.requestId &&
      e.messageId === recipientMessage.id), 'The routing receipt must identify the decrypted message');
    assert.equal(encrypted(staff[1].events, sent.requestId), undefined);
    assert.equal(encrypted(staff[0].events, absent), undefined);
    await waitFor(() => events.some(e => e.type === 'privateReceipt' && e.requestId === sent.requestId),
      'The peer must authenticate its decryption receipt');
    const cold = { receiptMs: Math.round(owner.receiptTimes.get(sent.requestId) - coldStart),
      uplinkJsonBytes: owner.privateUplink - coldUplink };

    console.log('WEB_ONLY');
    const webOnly = () => {
      const roster = events.findLast(e => e.type === 'presence')?.players ?? [];
      return [OWNER, WRITER].every(id => roster.some(p => p.playerUuid === id && !p.gameSession && p.webConnections > 0));
    };
    await waitFor(webOnly, 'Both participants should now have web sessions only');
    const staleConsent = session.send(target, '不允许普通私聊', undefined, consent);
    assert.ok(staleConsent.ok);
    await waitFor(() => events.some(e => e.type === 'error' && e.requestId === staleConsent.requestId &&
      e.error === 'private_required'), 'A departed game session must deny a readable copy');
    const denied = await rawRequest(OWNER, {type:'send',channel:'private',targetUuid:WRITER,
      requestId:crypto.randomUUID(),text:'不允许普通私聊'}, e => e.type === 'error');
    assert.equal(denied.error, 'private_required');
    // One established sender and one new sender can write to the same receiving device concurrently.
    const writer = staff[0];
    const nextSender = staff[1];
    await waitFor(() => nextSender.registeredEndpoints > 0, 'The second sender has an endpoint');
    const warmStart = performance.now();
    const warmUplink = owner.privateUplink;
    const firstPost = session.send(target, secret);
    const secondPost = nextSender.session.send(target, '首次握手');
    assert.ok(firstPost.ok && secondPost.ok);
    await waitFor(() => encrypted(writer.events, firstPost.requestId) &&
      writer.events.some(e => e.type === 'message' && e.message.encrypted &&
        e.message.id === 'private:' + OTHER + ':' + secondPost.requestId),
      () => 'Independent sender sessions did not both deliver: ' + JSON.stringify([events, ...staff.map(client => client.events)]
        .map(stream => stream.filter(e => e.type === 'error').slice(-4))));
    for (const [sender, post] of [[owner, firstPost], [nextSender, secondPost]]) {
      await waitFor(() => sender.events.some(e => e.type === 'privateReceipt' && e.requestId === post.requestId),
        'Each sender needs its own peer receipt');
    }
    assert.ok(!owner.sendSteps.some(({ requestId, step }) => requestId === firstPost.requestId && step.stage === 'waitingPeer'));
    const warm = { receiptMs: Math.round(owner.receiptTimes.get(firstPost.requestId) - warmStart),
      uplinkJsonBytes: owner.privateUplink - warmUplink };
    assert.ok(cold.uplinkJsonBytes > warm.uplinkJsonBytes);
    console.log('PRIVATE_SAMPLE ' + JSON.stringify({ cold, warm }));

    // Read both participants from mikd and confirm the actual contact fingerprint.
    const own = await session.privateIdentity({ type: 'devices' });
    assert.ok(own.approved && own.manage && own.record);
    const pinned = await writer.session.privateIdentity({ type: 'contact', owner: OWNER, fingerprint: own.record.root });
    assert.equal(pinned.pin, 'verified');


    // Stop consumption of the next history record and observe live delivery before releasing it.
    const paused = Promise.withResolvers();
    historyRead = paused.resolve;
    const resume = Promise.withResolvers();
    historyGate = resume.promise;
    const pendingPage = session.readHistory({channel: 'public'});
    await paused.promise;
    console.log('BROADCAST_STAFF');
    const streams = [events, ...staff.map(client => client.events)];
    const received = (stream, id) => stream.find(e => e.type === 'message' && e.message.id === id);
    const deadline = Date.now() + 5000;
    while (streams.some(stream => !received(stream, 'after-staff')) && Date.now() < deadline)
      await new Promise(resolve => setTimeout(resolve, 5));
    assert.ok(streams.every(stream => received(stream, 'after-staff')));
    const writerNotices = events.filter(event => event.type === 'message' &&
      event.message.kind === 'server' && event.message.subject.name === 'Writer');
    assert.deepEqual(writerNotices.map(event => event.message.content.template), ['webJoined']);
    resume.resolve();
    historyGate = undefined;
    assert.ok((await pendingPage).messages.length);
    assert.equal(received(events, 'staff-live'), undefined);
    const messages = staff.map(client => received(client.events, 'staff-live')?.message);
    assert.ok(messages.every(message => message?.channel === 'staff'));
    assert.deepEqual(messages[0], messages[1]);
    assert.equal(messages[0].content.map(part => part.text).join(''), 'management broadcast '.repeat(12).trim());

    const pqc = await loadChatPqc();
    const extra = [];
    for (let index = 0; index < 7; index++) {
      const signer = pqc.openSigner(crypto.getRandomValues(new Uint8Array(32)));
      extra.push(encode(signer.publicKey));
      signer.close();
    }
    for (const [index, key] of extra.entries()) {
      await session.privateIdentity({ type: 'approveDevice', version: own.record.version + index, key });
    }
    const full = await session.privateIdentity({ type: 'devices' });
    assert.equal(full.devices.length, 8, 'The maximum-sized signed manifest must fit in an authenticated record');
    await session.privateIdentity({ type: 'revokeDevice', version: full.record.version, key: extra[0] });
    const remaining = await session.privateIdentity({ type: 'devices' });
    assert.equal(remaining.devices.length, 7);
    assert.ok(!remaining.devices.some(device => device.key === extra[0]));
    await session.privateIdentity({ type: 'recoverRoot', version: remaining.record.version });
    const recovered = await session.privateIdentity({ type: 'devices' });
    assert.equal(recovered.devices.length, 1);
    assert.ok(recovered.approved && recovered.record.root !== own.record.root);
    const changed = await writer.session.privateIdentity({ type: 'contact', owner: OWNER });
    assert.equal(changed.pin, 'changed');
  } finally {
    for (const client of staff) client.session.stop();
  }
  console.log('REVOKE_OWNER');
  const revoked = () => events.some(event => event.type === 'closed' && event.reason === 'session_revoked');
  const revokeDeadline = Date.now() + 5000;
  while (!revoked() && Date.now() < revokeDeadline) await new Promise(resolve => setTimeout(resolve, 5));
  assert.ok(revoked(), 'Revocation must reach the application before transport teardown');
  assert.equal(session.hasHistory, false);
  console.log('PASSED');
} finally {
  session.stop();
}
