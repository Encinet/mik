import { join } from 'node:path';

const owner = '11111111-1111-4111-8111-111111111111';

async function attach(context) {
  const page = await context.newPage();
  await page.goto('https://mcmik.top/');
  await page.evaluate(async owner => {
    const {createPageChat} = await import('/client.js');
    const ready = Promise.withResolvers();
    const session = createPageChat(owner, 's'.repeat(64), {
      onEvent(event) { if (event.type === 'authorized') ready.resolve(); },
      onConnection(state) { if (state.status === 'error') ready.reject(Error(state.error)); },
      onDisconnect() {}, onDeliveryTimeout() {}, onRefreshAccount() {},
    });
    globalThis.testChat = session;
    session.retry();
    await ready.promise;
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
      return {ok:true};
    },
    async check(context) {
      const first = await attach(context);
      const second = await attach(context);
      if (admissions !== 1 || grants !== 1) throw Error(`Two tabs triggered ${admissions} admissions and ${grants} authorizations`);
      await first.close();
      const page = await second.evaluate(() => testChat.readHistory({ channel: 'public' }));
      if (!page.messages.length || grants !== 1)
        throw Error('The remaining tab lost its authorized public history after closing the first tab');
      await second.evaluate(() => testChat.stop());
      await second.close();
    },
  };
}
