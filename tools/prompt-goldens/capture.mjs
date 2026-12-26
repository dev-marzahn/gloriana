import { chromium } from 'playwright';
import http from 'node:http';
import { readFile, writeFile } from 'node:fs/promises';

const CASES = '/data';
const SILLYTAVERN = 'http://sillytavern:8000/';
const PROXY = 'http://capture:9000/v1';
const STUB_PORT = 9000;
const MODEL = 'model-1';
const STUB_REPLY = 'Hello from the stub host. This reply arrives in parts.';
const FIXED_MOMENT = new Date('2024-03-05T14:07:00Z');
const PRESET_NAME = 'Gloriana';
const STAGE_TIMEOUT_MS = 150_000;

const caseName = process.env.ITEM;
const fixture = JSON.parse(await readFile(`${CASES}/${caseName}/case.json`, 'utf8'));
if (isGlorianaOnly(fixture)) {
  console.log(`${caseName}: skipped, its summaryEntry or snippets are Gloriana-only and SillyTavern can't capture them`);
  process.exit(0);
}
const presetFile = await readFile(`${CASES}/preset.json`);

const generations = [];
startStub(generations);

const browser = await chromium.launch();
const page = await (await browser.newContext({ timezoneId: 'UTC', locale: 'en-US' })).newPage();
page.on('pageerror', (error) => console.error('page error:', error.message));
await stage('load', async () => {
  await page.goto(SILLYTAVERN);
  await page.locator('.onboarding').locator('xpath=ancestor::dialog').locator('.popup-button-ok').click({ timeout: 120_000 });
  await page.evaluate(() => new Promise((resolve) => SillyTavern.getContext().eventSource.on('app_ready', resolve)));
});
await stage('preset', importPreset);
await stage('connect', () => page.evaluate(connect, { source: sourceOf(fixture.format), proxy: PROXY, model: MODEL, contextTokens: fixture.contextTokens, replyTokens: fixture.replyTokens }));
const chats = await stage('arrange', () => page.evaluate(arrange, fixture));
await page.clock.setFixedTime(FIXED_MOMENT);

const golden = [];
for (const step of fixture.steps) {
  const before = generations.length;
  await stage(step.action, () => page.evaluate(perform, { step, chat: chats[step.chat ?? 0] }));
  if (generations.length !== before + 1) {
    throw new Error(`step ${JSON.stringify(step)} sent ${generations.length - before} requests, not 1`);
  }
  golden.push(projection(fixture.format, generations.at(-1)));
}

await writeFile(`${CASES}/${caseName}/golden.json`, `${JSON.stringify(golden, null, 2)}\n`);
console.log(`${caseName}: wrote ${golden.length} requests`);
await browser.close();
process.exit(0);

function isGlorianaOnly({ summaryEntry, steps }) {
  return summaryEntry !== undefined || steps.some(({ snippets }) => snippets !== undefined);
}

async function stage(name, run) {
  console.log(`${caseName}: ${name}`);
  let timer;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => reject(new Error(`${caseName}: ${name} took over ${STAGE_TIMEOUT_MS} ms`)), STAGE_TIMEOUT_MS);
  });
  try {
    return await Promise.race([run(), timeout]);
  } finally {
    clearTimeout(timer);
  }
}

function startStub(received) {
  http.createServer((request, response) => {
    let body = '';
    request.on('data', (chunk) => (body += chunk));
    request.on('end', () => {
      response.setHeader('content-type', 'application/json');
      if (request.url.endsWith('/models')) {
        response.end(JSON.stringify({ data: [{ id: MODEL }] }));
        return;
      }
      received.push(JSON.parse(body));
      response.end(JSON.stringify(request.url.endsWith('/messages') ? claudeReply() : openAiReply()));
    });
  }).listen(STUB_PORT, '0.0.0.0');
}

function claudeReply() {
  return { id: 'reply', type: 'message', role: 'assistant', content: [{ type: 'text', text: STUB_REPLY }], stop_reason: 'end_turn' };
}

function openAiReply() {
  return { id: 'reply', choices: [{ index: 0, message: { role: 'assistant', content: STUB_REPLY }, finish_reason: 'stop' }] };
}

function sourceOf(format) {
  const sources = { openai: 'openai', claude: 'claude' };
  if (!(format in sources)) throw new Error(`unknown format ${format}`);
  return sources[format];
}

function projection(format, body) {
  if (format === 'claude') {
    return {
      system: joinedText(body.system ?? []),
      messages: body.messages.map(({ role, content }) => ({ role, content: typeof content === 'string' ? content : joinedText(content) })),
    };
  }
  return { messages: body.messages };
}

function joinedText(blocks) {
  return blocks.map((block) => block.text).join('\n\n');
}

async function importPreset() {
  await page.setInputFiles('#openai_preset_import_file', { name: `${PRESET_NAME}.json`, mimeType: 'application/json', buffer: presetFile });
  await page.waitForFunction((name) => SillyTavern.getContext().chatCompletionSettings.preset_settings_openai === name, PRESET_NAME);
}

async function connect({ source, proxy, model, contextTokens, replyTokens }) {
  const ctx = SillyTavern.getContext();
  const { getStringHash } = await import('/scripts/utils.js');
  ctx.accountStorage.setItem(`Proxy_SkipConfirm_${getStringHash(proxy)}`, 'true');
  $('#main_api').val('openai').trigger('change');
  $('#chat_completion_source').val(source).trigger('change');
  $('#openai_reverse_proxy').val(proxy).trigger('input');
  $('#openai_proxy_access_key').val('stub-key').trigger('input');
  const settings = ctx.chatCompletionSettings;
  settings.stream_openai = false;
  settings.openai_model = model;
  settings.claude_model = model;
  settings.use_sysprompt = true;
  if (contextTokens !== undefined) {
    settings.max_context_unlocked = true;
    settings.openai_max_context = contextTokens;
  }
  if (replyTokens !== undefined) settings.openai_max_tokens = replyTokens;
  $('#api_button_openai').trigger('click');
  for (let waited = 0; ctx.onlineStatus === 'no_connection' && waited < 30_000; waited += 250) {
    await new Promise((resolve) => setTimeout(resolve, 250));
  }
}

async function arrange({ characters, chats = 1, lorebooks = [] }) {
  const ctx = SillyTavern.getContext();
  const worldInfo = await import('/scripts/world-info.js');
  const attachedTo = (target) => lorebooks.filter((book) => book.attach === target).map((book) => book.name);

  const asCreatedInSillyTavern = (entries) => Object.fromEntries(
    Object.entries(entries).map(([uid, entry]) => [uid, { ...structuredClone(worldInfo.newWorldInfoEntryTemplate), ...entry, uid: Number(uid) }]),
  );
  for (const book of lorebooks) await ctx.saveWorldInfo(book.name, { ...book.book, entries: asCreatedInSillyTavern(book.book.entries) }, true);
  await worldInfo.updateWorldInfoList();

  const avatars = [];
  for (const character of characters) {
    const [primary] = attachedTo(`character:${character.name}`);
    const form = new FormData();
    const fields = {
      ch_name: character.name,
      description: character.description ?? '',
      first_mes: character.greeting ?? '',
      mes_example: character.exampleMessages ?? '',
      world: primary ?? '',
      fav: 'false',
      depth_prompt_depth: '4',
      depth_prompt_role: 'system',
    };
    for (const key of ['personality', 'scenario', 'creator_notes', 'system_prompt', 'post_history_instructions', 'creator', 'character_version', 'tags', 'talkativeness', 'depth_prompt_prompt', 'alternate_greetings']) form.append(key, '');
    for (const [key, value] of Object.entries(fields)) form.append(key, value);
    const headers = ctx.getRequestHeaders();
    delete headers['Content-Type'];
    const response = await fetch('/api/characters/create', { method: 'POST', headers, body: form });
    if (!response.ok) throw new Error(`creating ${character.name} failed: ${response.status}`);
    avatars.push(await response.text());
  }

  for (const [index, character] of characters.entries()) {
    const extraBooks = attachedTo(`character:${character.name}`).slice(1);
    if (extraBooks.length) worldInfo.world_info.charLore = [...(worldInfo.world_info.charLore ?? []), { name: avatars[index].replace(/\.[^.]+$/, ''), extraBooks }];
  }
  const [personaBook] = attachedTo('persona');
  if (personaBook) ctx.powerUserSettings.persona_description_lorebook = personaBook;
  ctx.saveSettingsDebounced();

  await ctx.getCharacters();
  await ctx.selectCharacterById(ctx.characters.findIndex((character) => character.avatar === avatars[0]));
  const chatIds = [ctx.getCurrentChatId()];
  while (chatIds.length < chats) {
    await ctx.executeSlashCommandsWithOptions('/newchat');
    chatIds.push(ctx.getCurrentChatId());
  }

  for (const name of attachedTo('global')) await ctx.executeSlashCommandsWithOptions(`/world silent=true ${name}`);
  for (const [index, chatId] of chatIds.entries()) {
    const [chatBook] = attachedTo(`chat:${index}`);
    if (!chatBook) continue;
    await ctx.openCharacterChat(chatId);
    const opened = SillyTavern.getContext();
    opened.chatMetadata.world_info = chatBook;
    await opened.saveMetadata();
  }
  return chatIds;
}

async function perform({ step, chat }) {
  const ctx = SillyTavern.getContext();
  if (ctx.getCurrentChatId() !== chat) await ctx.openCharacterChat(chat);
  const ended = new Promise((resolve) => ctx.eventSource.once(ctx.eventTypes.GENERATION_ENDED, resolve));
  const started = {
    send: () => {
      $('#send_textarea').val(step.text);
      return ctx.generate('normal');
    },
    swipe: () => ctx.swipe.right(),
    continue: () => ctx.generate('continue'),
    impersonate: () => ctx.generate('impersonate'),
  }[step.action];
  if (!started) throw new Error(`unknown action ${step.action}`);
  await Promise.all([started(), ended]);
}
