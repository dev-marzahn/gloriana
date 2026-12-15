export function baseCardV3({
  name,
  creator,
  description,
  personality = 'Observant and steady.',
  scenario = 'A quiet evening by the coast.',
  firstMes = 'Welcome back.',
  creatorNotes = '',
  tags = [],
  characterBook = undefined,
}) {
  const data = {
    name,
    description,
    personality,
    scenario,
    first_mes: firstMes,
    mes_example: '<START>\n{{char}}: Take a seat.',
    creator_notes: creatorNotes,
    system_prompt: '',
    post_history_instructions: '',
    alternate_greetings: [],
    group_only_greetings: [],
    tags,
    creator,
    character_version: '1.0',
    extensions: {},
  };
  if (characterBook) {
    data.character_book = characterBook;
  }
  return {
    spec: 'chara_card_v3',
    spec_version: '3.0',
    data,
  };
}

export function baseCardV2({ name, creator, description, tags = [] }) {
  return {
    spec: 'chara_card_v2',
    spec_version: '2.0',
    name,
    description,
    personality: 'Methodical.',
    scenario: 'A stone archive.',
    first_mes: 'The ledger is open.',
    mes_example: '',
    data: {
      name,
      description,
      personality: 'Methodical.',
      scenario: 'A stone archive.',
      first_mes: 'The ledger is open.',
      mes_example: '',
      creator_notes: 'Imported from a v2 card.',
      system_prompt: '',
      post_history_instructions: '',
      alternate_greetings: [],
      tags,
      creator,
      character_version: '1.0',
      extensions: {},
    },
  };
}

export function worldInfoEntry(uid, {
  key,
  comment,
  content,
  characterFilter = { isExclude: false, names: [], tags: [] },
  order = 100,
  position = 0,
  constant = false,
  selective = true,
  depth = 4,
}) {
  return {
    uid,
    key,
    keysecondary: [],
    comment,
    content,
    constant,
    selective,
    order,
    position,
    disable: false,
    displayIndex: uid,
    addMemo: true,
    group: '',
    groupOverride: false,
    groupWeight: 100,
    sticky: 0,
    cooldown: 0,
    delay: 0,
    probability: 100,
    depth,
    useProbability: true,
    role: null,
    vectorized: false,
    excludeRecursion: false,
    preventRecursion: false,
    delayUntilRecursion: false,
    scanDepth: null,
    caseSensitive: null,
    matchWholeWords: null,
    useGroupScoring: null,
    automationId: '',
    triggers: [],
    characterFilter,
  };
}

export function basePreset({
  temperature = 0.8,
  topP = 0.9,
  topK = 0,
  frequencyPenalty = 0,
  presencePenalty = 0,
  seed = -1,
  extra = {},
} = {}) {
  return {
    chat_completion_source: 'openai',
    temperature,
    frequency_penalty: frequencyPenalty,
    presence_penalty: presencePenalty,
    top_p: topP,
    top_k: topK,
    top_a: 0,
    min_p: 0,
    repetition_penalty: 1,
    openai_max_context: 32000,
    openai_max_tokens: 1000,
    send_if_empty: '',
    impersonation_prompt: "[Write {{user}}'s next line.]",
    new_chat_prompt: '[The scene begins]',
    new_group_chat_prompt: '[The group gathers]',
    new_example_chat_prompt: '[Example]',
    continue_nudge_prompt: '[Continue.]',
    wi_format: '{0}',
    scenario_format: '{{scenario}}',
    personality_format: '{{personality}}',
    group_nudge_prompt: '[Reply as {{char}}.]',
    stream_openai: true,
    seed,
    prompts: [
      {
        identifier: 'main',
        name: 'Main Prompt',
        system_prompt: true,
        role: 'system',
        content: 'Play {{char}} in a scene with {{user}}.',
      },
      {
        identifier: 'worldInfoBefore',
        name: 'World Info (before)',
        system_prompt: true,
        marker: true,
      },
      {
        identifier: 'personaDescription',
        name: 'Persona Description',
        system_prompt: true,
        marker: true,
      },
      {
        identifier: 'charDescription',
        name: 'Char Description',
        system_prompt: true,
        marker: true,
      },
      {
        identifier: 'chatHistory',
        name: 'Chat History',
        system_prompt: true,
        marker: true,
      },
    ],
    prompt_order: [
      {
        character_id: 100001,
        order: [
          { identifier: 'main', enabled: true },
          { identifier: 'worldInfoBefore', enabled: true },
          { identifier: 'personaDescription', enabled: true },
          { identifier: 'charDescription', enabled: true },
          { identifier: 'chatHistory', enabled: true },
        ],
      },
    ],
    extensions: {},
    ...extra,
  };
}

export function formatJsonl(lines) {
  return `${lines.map((line) => JSON.stringify(line)).join('\n')}\n`;
}
