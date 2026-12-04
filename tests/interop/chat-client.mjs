import { createHash, X509Certificate } from 'node:crypto';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { createServer } from 'node:https';
import { createServer as createProxyServer } from 'node:http';
import { createRequire } from 'node:module';
import { createConnection } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { json } from 'node:stream/consumers';
import { sharedChatFixture } from './chat-shared-tabs.mjs';

const web = process.env.MIK_CHAT_WEB_PROJECT;
const publicKey = process.env.MIK_CHAT_PUBLIC_KEY;
const target = new URL(process.env.MIK_CHAT_INTEROP_URL);
const { CHAT_PROTOCOL_VERSION: version, CHAT_TRANSPORT_URL: endpoint } = await import(join(web, 'src/shared/config/service-config.ts'));
const { chromium, firefox } = createRequire(join(web, 'package.json'))('playwright-core');
const bundle = await Bun.build({
  entrypoints: [join(import.meta.dir, 'chat-browser.mjs')],
  target: 'browser',
  tsconfig: join(web, 'tsconfig.json'),
  plugins: [{ name: 'paired-client', setup(build) {
    build.onResolve({ filter: /^mikweb-chat\// }, ({ path }) => ({
      path: path === 'mikweb-chat/pqc-runtime' ? join(web, 'src/modules/chat/wasm/chat-pqc.ts')
        : join(web, 'src/modules/chat/lib/connection', path.slice('mikweb-chat/'.length) + '.ts'),
    }));
  } }],
});
if (!bundle.success) throw new AggregateError(bundle.logs, 'Could not bundle the browser client');
// Only the single-use ticket crosses from the fixture's private admission endpoint into Chromium.
async function issueTicket(player) {
  const response = await fetch(process.env.MIK_CHAT_ADMISSION_URL, {
    method: 'POST', headers: { 'content-type': 'application/json', Authorization: 'Bearer ' + process.env.MIK_CHAT_CONTROL_TOKEN },
    body: JSON.stringify({sessionRef: player[0].repeat(42) + 'A'}),
  });
  if (!response.ok) throw Error('Fixture could not issue a ticket: ' + response.status);
  return response.json();
}

async function openTunnel(directory, shared) {
  const keyFile = join(directory, 'tunnel.key');
  const certFile = join(directory, 'tunnel.crt');
  const openssl = Bun.spawnSync(['openssl', 'req', '-x509', '-newkey', 'ec',
    '-pkeyopt', 'ec_paramgen_curve:P-256', '-noenc', '-days', '1',
    '-subj', '/CN=mcmik.top', '-addext', 'subjectAltName=IP:127.0.0.1,DNS:mcmik.top,DNS:chat.mcmik.top',
    '-out', certFile, '-keyout', keyFile]);
  if (openssl.exitCode !== 0) throw Error(openssl.stderr.toString());
  const [key, cert] = await Promise.all([readFile(keyFile), readFile(certFile)]);
  const spki = new X509Certificate(cert).publicKey.export({ type: 'spki', format: 'der' });
  const pin = createHash('sha256').update(spki).digest('base64');
  const wasm = await readFile(join(web, 'src/modules/chat/wasm/chat-pqc.wasm'));
  const assets = new Map([
    ['/', ['text/html', '<link rel="icon" href="data:,"><title>Chat interop</title>']],
    ['/chat-browser.js', ['text/javascript', await bundle.outputs[0].text()]],
    ['/client.js', ['text/javascript', shared.client]],
    ['/worker/chat-session.worker.ts', ['text/javascript', shared.worker]],
    ['/chat-pqc.wasm', ['application/wasm', wasm]],
    ['/worker/chat-pqc.wasm', ['application/wasm', wasm]],
  ]);
  const gateway = createServer({ key, cert }, async (request, response) => {
    const asset = assets.get(request.url);
    if (request.method === 'GET' && asset) {
      response.writeHead(200, { 'content-type': asset[0] }).end(asset[1]);
      return;
    }
    if (request.method === 'POST' && request.url === '/api/chat/connect' &&
        request.headers.origin === 'https://mcmik.top' && request.headers.host === 'mcmik.top') {
      try {
        const result = await shared.grant(await json(request));
        response.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify(result));
      } catch (error) {
        console.error(error);
        response.writeHead(400).end();
      }
      return;
    }
    response.writeHead(404).end();
  });
  const sockets = new Set();
  gateway.on('upgrade', (request, client, head) => {
    const upstream = createConnection(Number(target.port), target.hostname);
    sockets.add(client);
    client.on('close', () => { sockets.delete(client); upstream.destroy(); });
    upstream.on('close', () => client.destroy());
    client.on('error', () => upstream.destroy());
    upstream.on('error', () => client.destroy());
    const headers = Object.entries(request.headers).filter(([name]) => name !== 'x-forwarded-proto');
    headers.push(['x-forwarded-proto', 'https']);
    upstream.write([`GET ${request.url} HTTP/1.1`, ...headers.map(([name, value]) => `${name}: ${value}`),
      '', ''].join('\r\n'));
    if (head.length) upstream.write(head);
    client.pipe(upstream).pipe(client);
  });
  await new Promise((resolve, reject) => {
    gateway.once('error', reject);
    gateway.listen(0, '127.0.0.1', resolve);
  });
  return { pin, port: gateway.address().port, close() {
    for (const socket of sockets) socket.destroy();
    return new Promise(resolve => gateway.close(resolve));
  } };
}

async function browserProxy(port) {
  const proxy = createProxyServer((_request, response) => response.writeHead(403).end());
  const sockets = new Set();
  proxy.on('connect', (request, client, head) => {
    if (!['mcmik.top:443', 'chat.mcmik.top:443'].includes(request.url)) {
      client.end('HTTP/1.1 403 Forbidden\r\n\r\n');
      return;
    }
    const upstream = createConnection(port, '127.0.0.1');
    sockets.add(client);
    upstream.on('connect', () => {
      client.write('HTTP/1.1 200 Connection established\r\n\r\n');
      if (head.length) upstream.write(head);
      client.pipe(upstream).pipe(client);
    });
    client.on('close', () => { sockets.delete(client); upstream.destroy(); });
    client.on('error', () => upstream.destroy());
    upstream.on('close', () => client.destroy());
    upstream.on('error', () => client.destroy());
  });
  await new Promise((resolve, reject) => {
    proxy.once('error', reject);
    proxy.listen(0, '127.0.0.1', resolve);
  });
  return {
    server: 'http://127.0.0.1:' + proxy.address().port,
    close: () => {
      for (const socket of sockets) socket.destroy();
      return new Promise(resolve => proxy.close(resolve));
    },
  };
}

const directory = await mkdtemp(join(tmpdir(), 'mik-chat-tunnel-'));
let tunnel;
let browser;
let proxy;
const useFirefox = process.env.MIK_CHAT_BROWSER === 'firefox';
try {
  const shared = await sharedChatFixture(web, publicKey, issueTicket);
  tunnel = await openTunnel(directory, shared);
  if (useFirefox) {
    proxy = await browserProxy(tunnel.port);
    browser = await firefox.launch({
      executablePath: process.env.MIK_CHAT_FIREFOX,
      proxy: { server: proxy.server },
    });
  } else browser = await chromium.launch({
    executablePath: process.env.MIK_CHAT_CHROMIUM,
    args: ['--ignore-certificate-errors-spki-list=' + tunnel.pin, '--no-proxy-server',
      '--host-resolver-rules=MAP mcmik.top:443 127.0.0.1:' + tunnel.port +
      ', MAP chat.mcmik.top:443 127.0.0.1:' + tunnel.port + ', MAP * ~NOTFOUND, EXCLUDE 127.0.0.1'],
  });
  const context = await browser.newContext({ ignoreHTTPSErrors: useFirefox });
  const outside = 'https://untrusted.example';
  if (!useFirefox) await context.grantPermissions(['local-network-access'], { origin: outside });
  const denied = await context.newPage();
  await denied.route(outside + '/', route => route.fulfill({ contentType: 'text/html', body: '<title>Origin check</title>' }));
  await denied.goto(outside + '/');
  const accepted = await denied.evaluate(({ endpoint, version }) => new Promise(resolve => {
    const socket = new WebSocket(endpoint, version);
    socket.onopen = () => { socket.close(); resolve(true); };
    socket.onerror = () => resolve(false);
  }), { endpoint, version });
  if (accepted) throw Error('Wrong website origin was accepted');
  await denied.close();
  if (!useFirefox) await context.grantPermissions(['local-network-access'], { origin: 'https://mcmik.top' });
  const page = await context.newPage();
  await page.goto('https://mcmik.top/');
  page.on('console', msg => { if (msg.type() === 'log') console.log(msg.text()); else console.error(msg.text()); });
  await page.evaluate(config => { globalThis.interop = config; }, {
    publicKey, version, uncompressed: process.env.MIK_CHAT_NO_DEFLATE === 'true',
  });
  await page.exposeFunction('issueChatTicket', issueTicket);
  await shared.check(context);
  await page.evaluate(async () => { await import('/chat-browser.js'); });
} finally {
  await browser?.close();
  await proxy?.close();
  await tunnel?.close();
  await rm(directory, { recursive: true, force: true });
}
