(() => {
  const ejs = globalThis.ejs;
  const RealDate = Date;
  const UNAVAILABLE = [
    'execute', 'SillyTavern', 'faker', 'toastr', '$', '_', 'variables', 'define', 'evalTemplate',
    'getprp', 'getpreset', 'getPresetPrompt', 'getqr', 'getQuickReply', 'getChara', 'getchr', 'getWorldInfo',
    'getLocalVar', 'getGlobalVar', 'getMessageVar', 'setLocalVar', 'setGlobalVar', 'setMessageVar',
    'incLocalVar', 'incGlobalVar', 'incMessageVar', 'decLocalVar', 'decGlobalVar', 'decMessageVar',
    'delLocalVar', 'delGlobalVar', 'delMessageVar', 'insvar', 'insertLocalVar', 'insertGlobalVar',
    'insertMessageVar', 'patchVariables', 'applyVarYamlAnnotate', 'findVariables', 'injectPrompt',
    'getPromptsInjected', 'hasPromptsInjected', 'characterId', 'assistantName', 'charAvatar', 'userAvatar',
    'groups', 'groupId', 'charLoreBook', 'userLoreBook', 'chatLoreBook', 'lastUserMessageId',
    'lastCharMessageId', 'lastMessageId',
  ];
  const LOCAL_DATE_PARTS = ['FullYear', 'Month', 'Date', 'Day', 'Hours', 'Minutes', 'Seconds', 'Milliseconds'];

  class EjsUnavailableError extends Error {
    constructor(name) {
      super(`${name} is not available in Gloriana`);
      this.name = 'EjsUnavailableError';
    }
  }

  let chat = null;
  let variables = null;
  let writes = null;

  const isOutOfMemory = (error) => error instanceof InternalError && error.message === 'out of memory';

  const seeded = (seed) => {
    let state = seed | 0;
    return () => {
      state = (state + 0x6d2b79f5) | 0;
      let t = Math.imul(state ^ (state >>> 15), 1 | state);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  };

  const clockDate = (epochMillis, offsetMillis) => {
    function ClockDate(...args) {
      if (new.target === undefined) return new ClockDate().toString();
      return Reflect.construct(RealDate, args.length === 0 ? [epochMillis] : args, new.target);
    }
    const prototype = RealDate.prototype;
    ClockDate.prototype = prototype;
    ClockDate.now = () => epochMillis;
    ClockDate.parse = RealDate.parse;
    ClockDate.UTC = RealDate.UTC;
    prototype.constructor = ClockDate;
    prototype.getTimezoneOffset = () => -offsetMillis / 60000;
    for (const part of LOCAL_DATE_PARTS) {
      prototype[`get${part}`] = function () {
        return new RealDate(this.getTime() + offsetMillis)[`getUTC${part}`]();
      };
    }
    Object.freeze(prototype);
    return ClockDate;
  };

  const locked = (target, name, value) => {
    Object.defineProperty(target, name, { value: Object.freeze(value), writable: false, configurable: false });
  };

  const readValue = (text) => {
    if (text === undefined) return undefined;
    const number = Number(text);
    return text.trim() !== '' && String(number) === text ? number : text;
  };

  const writtenValue = (value) => {
    if (typeof value === 'string') return value;
    if (value !== null && typeof value === 'object') return JSON.stringify(value);
    return String(value);
  };

  const STORES = new Map([['local', 'chat'], ['message', 'chat'], ['global', 'global']]);

  const storeOf = (scope) => {
    if (!STORES.has(scope)) throw new EjsUnavailableError(`The variable scope '${scope}'`);
    return STORES.get(scope);
  };

  const optionsOf = (options) => (typeof options === 'string' ? { scope: options } : options ?? {});

  const stored = (key, scope) => {
    if (scope === undefined || scope === 'cache') return readValue(variables.chat[key] ?? variables.global[key]);
    return readValue(variables[storeOf(scope)][key]);
  };

  const write = (key, value, scope = 'message') => {
    const target = storeOf(scope);
    if (value === undefined) {
      delete variables[target][key];
      writes.push({ scope, name: key });
    } else {
      variables[target][key] = writtenValue(value);
      writes.push({ scope, name: key, value: variables[target][key] });
    }
    return value;
  };

  const getvar = (key, options) => {
    const { scope, defaults } = optionsOf(options);
    return stored(key, scope) ?? defaults;
  };

  const setvar = (key, value, options) => write(key, value, optionsOf(options).scope);

  const added = (key, amount, options) => {
    const { inscope, outscope, defaults } = optionsOf(options);
    return write(key, (stored(key, inscope) ?? defaults ?? 0) + amount, outscope);
  };

  const incvar = (key, value = 1, options) => added(key, value, options);

  const decvar = (key, value = 1, options) => added(key, -value, options);

  const delvar = (key, index, options) => {
    if (index !== undefined) throw new EjsUnavailableError('delvar with an index');
    return write(key, undefined, optionsOf(options).scope);
  };

  const withRole = (role) => chat.messages.filter((message) => !role || message.role === role);

  const getChatMessage = (index, role) => {
    const messages = withRole(role);
    return messages[index > -1 ? index : messages.length + index]?.text ?? '';
  };

  const getChatMessages = (startOrCount = chat.messages.length, endOrRole, role) => {
    const texts = (from, to, by) => withRole(by).slice(from, to).map((message) => message.text);
    if (!(startOrCount > 0 || startOrCount < 0)) return [];
    if (typeof endOrRole === 'number') return texts(startOrCount, endOrRole, role);
    return startOrCount > 0 ? texts(0, startOrCount, endOrRole) : texts(startOrCount, undefined, endOrRole);
  };

  const matchChatMessages = (pattern, options = {}) => {
    const patterns = Array.isArray(pattern) ? pattern : [pattern];
    const messages = getChatMessages(options.start ?? -2, options.end, options.role);
    return messages.some((text) => (options.and
      ? patterns.every((it) => text.match(it))
      : patterns.some((it) => text.match(it))));
  };

  const characterTemplate = (fields) => {
    if (!fields.name) return '';
    const lines = [`<${fields.name}>`];
    if (fields.system_prompt) lines.push(`System: ${fields.system_prompt}`);
    lines.push(`name: ${fields.name}`);
    if (fields.personality) lines.push(`personality: ${fields.personality}`);
    if (fields.description) lines.push(`description: ${fields.description}`);
    if (fields.message_example) lines.push('example:', fields.message_example);
    if (fields.depth_prompt) lines.push(`System: ${fields.depth_prompt}`);
    return `${lines.join('\n')}\n</${fields.name}>`;
  };

  const getchar = (name, template, data = {}) => {
    const fields = chat.character;
    if (name !== undefined && name !== fields.name) return '';
    const locals = { ...fields, ...data };
    return template === undefined ? characterTemplate(locals) : ejs.render(template, locals, { _with: true });
  };

  const titled = (entry, title) => (title instanceof RegExp ? title.test(entry.title) : entry.title === title);

  const getwi = async (lorebookOrTitle, titleOrData) => {
    const named = typeof titleOrData === 'string' || titleOrData instanceof RegExp;
    const title = named ? titleOrData : lorebookOrTitle;
    const lorebooks = named ? chat.lorebooks.filter((it) => it.name === lorebookOrTitle) : chat.lorebooks;
    const entry = lorebooks.flatMap((it) => it.entries).find((it) => titled(it, title));
    return entry === undefined ? '' : renderTemplate(entry.content);
  };

  const locals = () => {
    const context = chat.context;
    const bound = {
      getvar, setvar, incvar, decvar, delvar, getchar, getwi, getChatMessage, getChatMessages, matchChatMessages,
      char: context.char,
      user: context.user,
      chat_id: context.chat_id,
      charName: context.char,
      userName: context.user,
      chatId: context.chat_id,
      lastUserMessage: context.lastUserMessage,
      lastCharMessage: context.lastCharMessage,
    };
    for (const name of UNAVAILABLE) {
      Object.defineProperty(bound, name, {
        get() {
          throw new EjsUnavailableError(name);
        },
      });
    }
    return bound;
  };

  const rethrow = (error, source, filename, line) => {
    if (error instanceof Error && !isOutOfMemory(error)) error.ejsLine = line;
    throw error;
  };

  const renderTemplate = async (template) => {
    if (!template.includes('<%')) return template;
    const render = ejs.compile(template, { async: true, client: true, outputFunctionName: 'print', _with: true });
    return render(locals(), (value) => value, () => '', rethrow);
  };

  const failure = (error) => {
    const message = String(error?.message ?? error).replace(/ while compiling ejs[\s\S]*$/, '');
    const name = error instanceof Error ? `${error.name}: ` : '';
    return { error: `${name}${message}`, line: error?.ejsLine ?? null };
  };

  locked(globalThis, 'gloriana', {
    start(contextJson) {
      if (chat !== null) throw new Error('Gloriana has already started');
      chat = JSON.parse(contextJson);
      Math.random = seeded(chat.seed);
      locked(globalThis, 'Math', Math);
      locked(globalThis, 'Date', clockDate(chat.clock.epochMillis, chat.clock.utcOffsetSeconds * 1000));
    },

    async render(template, variablesJson) {
      variables = JSON.parse(variablesJson);
      writes = [];
      try {
        const text = await renderTemplate(template);
        return JSON.stringify({ text, writes });
      } catch (error) {
        if (isOutOfMemory(error)) throw error;
        return JSON.stringify(failure(error));
      }
    },
  });
})();
