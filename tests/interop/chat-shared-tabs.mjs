import { join } from 'node:path';

const owner = '11111111-1111-4111-8111-111111111111';

async function attach(context) {
  const page = await context.newPage();
  await page.goto('https://mcmik.top/');
  await page.evaluate(async owner => {
    const {createPageChat} = await import('/client.js');
    const attached = Promise.withResolvers();
    const ready = Promise.withResolvers();
    const events = [];
    const states = [];
    const session = createPageChat(owner, 's'.repeat(64), {
      onEvent(event) {
        events.push(event.type);
        if (event.type === 'authorized') ready.resolve();
      },
      onConnection(state) {
        states.push(state.status);
        if (state.status === 'authorizing' || state.status === 'online') attached.resolve();
        if (state.status === 'error') {
          attached.reject(Error(state.error));
          ready.reject(Error(state.error));
        }
      },
      onDisconnect() {}, onDeliveryTimeout() {}, onRefreshAccount() {},
    });
    globalThis.testChat = session;
    globalThis.chatHandshake = { events, states, ready: ready.promise };
    session.retry();
    await attached.promise;
  }, owner);
  return page;
}

export async function sharedChatFixture(web, publicKey, issueTicket) {
  async function bundle(entry) {
    const result = await Bun.build({
      entrypoints: [join(web, 'src/modules/chat', entry)], target: 'browser', tsconfig: join(web, 'tsconfig.json'),
      define: { 'process.env.NEXT_PUBLIC_WEB_CHAT_PUBLIC_KEY': JSON.stringify(publicKey) },
    });
    if (!result.success) throw new AggregateError(result.logs, 'Shared chat client build failed');
    return result.outputs[0].text();
  }
  const [client, worker] = await Promise.all([
    bundle('lib/connection/shared-chat-client.ts'), bundle('worker/chat-session.worker.ts'),
  ]);
  const players = [owner, '22222222-2222-4222-8222-222222222222', '33333333-3333-4333-8333-333333333333'];
  let admissions = 0;
  let grants = 0;
  const sharedRequest = Promise.withResolvers();
  const sharedResponse = Promise.withResolvers();
  return {
    client, worker,
    async grant(request) {
      const playerUuid = request.chatScope === 's'.repeat(64) ? owner :
        players.find(player => player[0].repeat(64) === request.chatScope);
      if (!playerUuid) throw Error('Missing website session binding');
      if (request.type === 'admit') {
        admissions++;
        return issueTicket(playerUuid);
      }
      if (request.type !== 'authorize') throw Error('Unexpected connect operation');
      grants++;
      console.log('AUTHORIZE ' + JSON.stringify({ connectionId: request.connectionId, channelBinding: request.channelBinding, playerUuid }));
      if (request.chatScope === 's'.repeat(64)) {
        sharedRequest.resolve();
        await sharedResponse.promise;
      }
      return {ok:true};
    },
    async check(context) {
      const first = await attach(context);
      await sharedRequest.promise;
      const second = await attach(context);
      const tabs = [first, second];
      try {
        for (const tab of tabs) await tab.evaluate(() => {
          if (chatHandshake.states.includes('online') || chatHandshake.events.length || testChat.hasHistory)
            throw Error('Shared tab received chat access before HTTP authorization');
        });
      } finally {
        sharedResponse.resolve();
      }
      await Promise.all(tabs.map(tab => tab.evaluate(async () => {
        await chatHandshake.ready;
        if (chatHandshake.states.filter(state => state === 'online').length !== 1 || !testChat.hasHistory)
          throw Error('Shared tab did not go online once after HTTP authorization');
      })));
      if (admissions !== 1 || grants !== 1) throw Error(`Two tabs triggered ${admissions} admissions and ${grants} authorizations`);
      const readDevices = async (tab) => tab.evaluate(() => testChat.privateIdentity({ type: 'devices' }));
      const devices = await readDevices(first);
      if (devices.type !== 'devices' || !devices.manage || !devices.approved || devices.devices.length !== 1)
        throw Error('The worker could not establish the account device manifest over the WebSocket');
      await first.close();
      const remaining = await readDevices(second);
      if (!remaining.approved || remaining.record.root !== devices.record.root)
        throw Error('The remaining tab lost access to the registered device manifest');
      const page = await second.evaluate(() => testChat.readHistory({ channel: 'public' }));
      if (!page.messages.length || grants !== 1)
        throw Error('The remaining tab lost its authorized public history after closing the first tab');
      await second.evaluate(() => testChat.stop());
      await second.close();
    },
  };
}
