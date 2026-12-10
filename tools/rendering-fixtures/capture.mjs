import { chromium } from 'playwright';
import { createHash } from 'node:crypto';
import { readFile, writeFile } from 'node:fs/promises';

const FIXTURES = '/data';
const SILLYTAVERN = 'http://sillytavern:8000/';
const PROMPT_TEMPLATE_REPO = 'https://github.com/zonde306/ST-Prompt-Template';
const PROMPT_TEMPLATE_TAG = '1.16';
const PROMPT_TEMPLATE_BUNDLE_SHA256 = 'a88e87348ecd3b86c11815b3e59e58a22c277012d23b97f91ab0869b794f592d';
const STAGE_TIMEOUT_MS = 150_000;

const fixtureName = process.env.ITEM;
const fixture = JSON.parse(await readFile(`${FIXTURES}/${fixtureName}/fixture.json`, 'utf8'));
const usesEjs = (fixture.card.data.first_mes ?? '').includes('<%');

const browser = await chromium.launch();
const page = await (await browser.newContext({ timezoneId: 'UTC', locale: 'en-US' })).newPage();
const pageErrors = [];
page.on('pageerror', (error) => pageErrors.push(error.message));

const sillyTavernVersion = await stage('load', async () => {
  const versionResponse = await fetch(`${SILLYTAVERN}version`);
  if (!versionResponse.ok) throw new Error(`version request failed: ${versionResponse.status}`);
  const versionInfo = await versionResponse.json();
  await page.goto(SILLYTAVERN);
  await page.locator('.onboarding').locator('xpath=ancestor::dialog').locator('.popup-button-ok').click({ timeout: 120_000 });
  await page.evaluate(() => new Promise((resolve) => SillyTavern.getContext().eventSource.on('app_ready', resolve)));
  return versionInfo.pkgVersion;
});

let promptTemplateVersion = null;
if (usesEjs) {
  promptTemplateVersion = await stage('prompt-template', installPromptTemplate);
}

const imported = await stage('import', () => importCard(fixture));
const captured = await stage('capture', () => captureFixture(fixture, imported, usesEjs));

const golden = {
  sillyTavernVersion,
  ...(promptTemplateVersion ? { promptTemplateVersion } : {}),
  fixture: fixture.name,
  expectedTier: fixture.expectedTier,
  greetingHtml: captured.greetingHtml,
  greetingText: captured.greetingText,
  ...(captured.ejsError ? { ejsError: captured.ejsError } : {}),
  regexOutputs: captured.regexOutputs,
  pageErrors,
};

await writeFile(`${FIXTURES}/${fixtureName}/golden.json`, `${JSON.stringify(golden, null, 2)}\n`);
console.log(`${fixtureName}: wrote golden.json`);
await browser.close();
process.exit(0);

async function stage(name, run) {
  console.log(`${fixtureName}: ${name}`);
  let timer;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => reject(new Error(`${fixtureName}: ${name} took over ${STAGE_TIMEOUT_MS} ms`)), STAGE_TIMEOUT_MS);
  });
  try {
    return await Promise.race([run(), timeout]);
  } finally {
    clearTimeout(timer);
  }
}

async function installPromptTemplate() {
  await page.evaluate(async ({ url, branch }) => {
    const ctx = SillyTavern.getContext();
    const installResponse = await fetch('/api/extensions/install', {
      method: 'POST',
      headers: ctx.getRequestHeaders(),
      body: JSON.stringify({ url, global: false, branch }),
    });
    if (!installResponse.ok) throw new Error(`installing ST-Prompt-Template failed: ${installResponse.status}`);
  }, { url: PROMPT_TEMPLATE_REPO, branch: PROMPT_TEMPLATE_TAG });
  const bundleResponse = await fetch(`${SILLYTAVERN}scripts/extensions/third-party/ST-Prompt-Template/dist/index.js`);
  if (!bundleResponse.ok) throw new Error(`fetching ST-Prompt-Template bundle failed: ${bundleResponse.status}`);
  const bundleHash = createHash('sha256').update(Buffer.from(await bundleResponse.arrayBuffer())).digest('hex');
  if (bundleHash !== PROMPT_TEMPLATE_BUNDLE_SHA256) {
    throw new Error(`ST-Prompt-Template bundle sha256 ${bundleHash} does not match pinned ${PROMPT_TEMPLATE_BUNDLE_SHA256}`);
  }
  await page.reload();
  await page.waitForFunction(() => Boolean(window.EjsTemplate && typeof window.EjsTemplate.evalTemplate === 'function'), null, { timeout: 60_000 });
  return PROMPT_TEMPLATE_TAG;
}

async function importCard(item) {
  return page.evaluate(async (fixtureItem) => {
    const ctx = SillyTavern.getContext();
    const form = new FormData();
    const file = new File([JSON.stringify(fixtureItem.card)], `${fixtureItem.name}.json`, { type: 'application/json' });
    form.append('avatar', file);
    form.append('file_type', 'json');
    form.append('user_name', ctx.name1);
    const headers = ctx.getRequestHeaders();
    delete headers['Content-Type'];
    const response = await fetch('/api/characters/import', { method: 'POST', headers, body: form });
    if (!response.ok) throw new Error(`import ${fixtureItem.name} failed: ${response.status}`);
    const data = await response.json();
    if (data.error) throw new Error(`import ${fixtureItem.name} error: ${data.error}`);
    await ctx.getCharacters();
    const expectedAvatar = `${data.file_name}.png`;
    const character = ctx.characters.find((entry) => entry.avatar === expectedAvatar);
    if (!character) throw new Error(`imported character ${expectedAvatar} not found`);
    return character.avatar;
  }, item);
}

async function captureFixture(item, avatar, checkEjs) {
  await page.evaluate(async ({ targetAvatar, observeEjs }) => {
    window.__capturedEjsError = null;
    if (observeEjs) {
      const record = (value) => {
        if (!window.__capturedEjsError && value) window.__capturedEjsError = String(value);
      };
      const originalConsoleError = console.error.bind(console);
      console.error = (...args) => {
        const text = args.map((arg) => (arg instanceof Error ? arg.message : String(arg))).join(' ');
        if (text.includes('ejs') || text.includes('EJS') || text.includes('Prompt Template')) record(text);
        originalConsoleError(...args);
      };
      if (window.toastr && typeof window.toastr.error === 'function') {
        const originalToastrError = window.toastr.error.bind(window.toastr);
        window.toastr.error = (message, title, options) => {
          record(message);
          return originalToastrError(message, title, options);
        };
      }
    }
    const ctx = SillyTavern.getContext();
    const allowed = ctx.extensionSettings.character_allowed_regex ?? [];
    if (!allowed.includes(targetAvatar)) {
      ctx.extensionSettings.character_allowed_regex = [...allowed, targetAvatar];
      ctx.saveSettingsDebounced();
    }
    const index = ctx.characters.findIndex((character) => character.avatar === targetAvatar);
    await ctx.selectCharacterById(index);
  }, { targetAvatar: avatar, observeEjs: checkEjs });

  await page.waitForFunction(() => {
    const node = document.querySelector('#chat .mes .mes_text');
    return Boolean(node && node.innerHTML.trim().length > 0);
  }, null, { timeout: 30_000 });

  return page.evaluate(async (fixtureItem) => {
    const engine = await import('/scripts/extensions/regex/engine.js');
    const messageNode = document.querySelector('#chat .mes .mes_text');
    const greetingHtml = messageNode ? messageNode.innerHTML : '';
    const greetingText = messageNode ? messageNode.innerText : '';
    const rawGreeting = fixtureItem.card.data.first_mes ?? '';

    const regexOutputs = (fixtureItem.regexScripts ?? []).map((entry) => ({
      scriptName: entry.script.scriptName,
      scope: entry.scope,
      valid: entry.valid,
      input: rawGreeting,
      output: engine.runRegexScript(entry.script, rawGreeting),
    }));

    return { greetingHtml, greetingText, ejsError: window.__capturedEjsError, regexOutputs };
  }, item);
}
