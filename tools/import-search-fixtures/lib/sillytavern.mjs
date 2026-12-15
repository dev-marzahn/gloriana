import path from 'node:path';
import {
  buildCardPng,
  buildSyntheticPng,
  cleanDir,
  writeFileEnsureDir,
  writeJson,
} from './binary.mjs';
import {
  baseCardV2,
  baseCardV3,
  basePreset,
  formatJsonl,
  worldInfoEntry,
} from './formats.mjs';

export function buildSillyTavernDataFixture(outDir) {
  cleanDir(outDir);

  const characters = [
    {
      file: 'Alden.png',
      seed: 11,
      chunk: 'ccv3',
      card: baseCardV3({
        name: 'Alden',
        creator: 'mariner',
        description: 'Keeper of the north breakwater lantern.',
        tags: ['harbor', 'lighthouse'],
      }),
    },
    {
      file: 'Bryn.png',
      seed: 22,
      chunk: 'ccv3',
      card: baseCardV3({
        name: 'Bryn',
        creator: 'cartographer',
        description: 'Draws coastal soundings in waterproof ink.',
        tags: ['compass'],
      }),
    },
    {
      file: 'Cael.png',
      seed: 33,
      chunk: 'chara',
      card: baseCardV2({
        name: 'Cael',
        creator: 'chronicler',
        description: 'Catalogues shipping manifests from three centuries.',
        tags: ['archives'],
      }),
    },
    {
      file: 'Dara.png',
      seed: 44,
      chunk: 'ccv3',
      card: baseCardV3({
        name: 'Dara',
        creator: 'glassblower',
        description: 'Grinds Fresnel lenses by hand.',
        tags: ['atelier'],
      }),
    },
  ];

  for (const ch of characters) {
    writeFileEnsureDir(path.join(outDir, 'characters', ch.file), buildCardPng(ch.seed, ch.card, ch.chunk));
  }

  writeFileEnsureDir(path.join(outDir, 'User Avatars', 'persona-rowan.png'), buildSyntheticPng(51));
  writeFileEnsureDir(path.join(outDir, 'User Avatars', 'persona-sage.png'), buildSyntheticPng(52));

  const harborChronicles = {
    name: 'Harbor Chronicles',
    entries: {
      '0': worldInfoEntry(0, {
        key: ['belltower', 'fogbell'],
        comment: 'Harbor belltower',
        content: 'The brass belltower rings three times when the tide turns.',
        characterFilter: { isExclude: false, names: [], tags: ['1700000000001'] },
        order: 110,
        position: 0,
      }),
      '1': worldInfoEntry(1, {
        key: ['sextant'],
        comment: 'Navigator sextant',
        content: 'Every navigator carries a calibrated brass sextant.',
        characterFilter: { isExclude: false, names: ['Bryn.png'], tags: ['1700000000002'] },
        order: 95,
        position: 1,
      }),
      '2': worldInfoEntry(2, {
        key: ['tidechart'],
        comment: 'Restricted tide chart',
        content: 'Only harbor pilots outside the archive hold the inner chart.',
        characterFilter: { isExclude: true, names: [], tags: ['1700000000003'] },
        order: 80,
        position: 4,
        depth: 3,
      }),
    },
  };

  const mistValleys = {
    name: 'Mist Valleys',
    entries: {
      '0': worldInfoEntry(0, {
        key: ['mist', 'moor'],
        comment: 'Highland mist',
        content: 'Low cloud gathers over the moor after dusk.',
        order: 100,
        position: 0,
      }),
    },
  };

  writeJson(path.join(outDir, 'worlds', 'HarborChronicles.json'), harborChronicles);
  writeJson(path.join(outDir, 'worlds', 'MistValleys.json'), mistValleys);

  const voyagerPreset = basePreset({
    temperature: 0.77,
    topP: 0.88,
    topK: 42,
    frequencyPenalty: 0.15,
    presencePenalty: 0.25,
    seed: 1234,
    extra: {
      reverse_proxy: 'https://MARKER-ST-PROXY.example/v1',
      proxy_password: 'MARKER-ST-PROXY-PASSWORD',
      custom_url: 'https://MARKER-ST-CUSTOM-URL.example/v1',
      custom_include_headers: 'Authorization: Bearer MARKER-ST-CUSTOM-HEADER',
      custom_include_body: 'MARKER-ST-CUSTOM-BODY: 1',
      custom_exclude_body: 'MARKER-ST-CUSTOM-EXCLUDE',
    },
  });
  const lanternPreset = basePreset({ temperature: 0.65, topP: 0.92 });
  writeJson(path.join(outDir, 'OpenAI Settings', 'Voyager.json'), voyagerPreset);
  writeJson(path.join(outDir, 'OpenAI Settings', 'Lantern.json'), lanternPreset);

  writeJson(path.join(outDir, 'settings.json'), buildSettings());
  writeJson(path.join(outDir, 'secrets.json'), {
    api_key_openai: 'MARKER-ST-SECRET-OPENAI-KEY',
    api_key_claude: 'MARKER-ST-SECRET-CLAUDE-KEY',
  });

  writeSillyTavernChats(outDir);

  writeJson(path.join(outDir, 'groups', 'harbor-council.json'), {
    id: 'harbor-council',
    name: 'Harbor Council',
    members: ['Alden.png', 'Bryn.png'],
    chat_id: 'harbor-council-2026-11-05',
  });

  writeJson(path.join(outDir, 'themes', 'MidnightSlate.json'), {
    name: 'Midnight Slate',
    main_text_color: 'rgba(230, 232, 236, 1)',
    blur_tint_color: 'rgba(20, 24, 30, 0.8)',
  });

  writeJson(path.join(outDir, 'manifest.json'), buildManifest());
}

function buildSettings() {
  return {
    firstRun: false,
    username: 'Rowan',
    user_avatar: 'persona-rowan.png',
    main_api: 'openai',
    power_user: {
      personas: {
        'persona-rowan.png': 'Rowan',
        'persona-sage.png': 'Sage',
      },
      persona_descriptions: {
        'persona-rowan.png': {
          description: 'A quiet archivist carrying a brass notebook.',
          position: 0,
          depth: 2,
          role: 0,
          lorebook: '',
          title: 'Archivist',
        },
        'persona-sage.png': {
          description: 'A travelling botanist sketching coastal ferns.',
          position: 0,
          depth: 2,
          role: 0,
          lorebook: '',
          title: 'Botanist',
        },
      },
      default_persona: 'persona-rowan.png',
    },
    tags: [
      { id: '1700000000001', name: 'Harbor', color: 'rgba(45, 92, 130, 1)' },
      { id: '1700000000002', name: 'Navigator', color: 'rgba(62, 118, 94, 1)' },
      { id: '1700000000003', name: 'Archive', color: 'rgba(112, 74, 52, 1)' },
    ],
    tag_map: {
      'Alden.png': ['1700000000001', '1700000000002'],
      'Bryn.png': ['1700000000002'],
      'Cael.png': ['1700000000003'],
    },
    extension_settings: {
      regex: [
        {
          id: 'st-regex-01',
          scriptName: 'Collapse double spaces',
          findRegex: '/  +/g',
          replaceString: ' ',
          trimStrings: [],
          placement: [2],
          disabled: false,
          markdownOnly: true,
          promptOnly: false,
          runOnEdit: false,
          substituteRegex: 0,
          minDepth: null,
          maxDepth: null,
        },
        {
          id: 'st-regex-02',
          scriptName: 'Normalize dashes',
          findRegex: '/--/g',
          replaceString: '—',
          trimStrings: [],
          placement: [2],
          disabled: false,
          markdownOnly: true,
          promptOnly: false,
          runOnEdit: false,
          substituteRegex: 0,
          minDepth: null,
          maxDepth: null,
        },
      ],
    },
  };
}

function writeSillyTavernChats(outDir) {
  writeFileEnsureDir(
    path.join(outDir, 'chats', 'Alden', 'Alden - 2026-11-01@10h00m00s.jsonl'),
    formatJsonl([
      { chat_metadata: {}, user_name: 'Rowan', character_name: 'Alden' },
      {
        name: 'Alden',
        is_user: false,
        is_system: false,
        send_date: '2026-11-01T10:00:00.000Z',
        mes: 'The lantern is trimmed for the night.',
        extra: {},
        swipe_id: 0,
        swipes: ['The lantern is trimmed for the night.', 'Fog is rolling past the outer buoy.'],
        swipe_info: [
          { send_date: '2026-11-01T10:00:00.000Z', extra: {} },
          { send_date: '2026-11-01T10:00:05.000Z', extra: {} },
        ],
      },
      {
        name: 'Rowan',
        is_user: true,
        is_system: false,
        send_date: '2026-11-01T10:01:00.000Z',
        mes: 'Did the packet boat clear the bar?',
        extra: {},
      },
      {
        name: 'Alden',
        is_user: false,
        is_system: false,
        send_date: '2026-11-01T10:01:30.000Z',
        mes: 'Half an hour ago, under reefed sail.',
        extra: {},
        swipe_id: 0,
        swipes: ['Half an hour ago, under reefed sail.'],
        swipe_info: [{ send_date: '2026-11-01T10:01:30.000Z', extra: {} }],
      },
    ]),
  );

  writeFileEnsureDir(
    path.join(outDir, 'chats', 'Alden', 'Alden - 2026-11-02@14h30m00s.jsonl'),
    formatJsonl([
      { chat_metadata: {}, user_name: 'Rowan', character_name: 'Alden' },
      {
        name: 'Alden',
        is_user: false,
        is_system: false,
        send_date: '2026-11-02T14:30:00.000Z',
        mes: 'Storm glass is steady today.',
        extra: {},
        swipe_id: 0,
        swipes: ['Storm glass is steady today.'],
        swipe_info: [{ send_date: '2026-11-02T14:30:00.000Z', extra: {} }],
      },
      {
        name: 'Rowan',
        is_user: true,
        is_system: true,
        send_date: '2026-11-02T14:31:00.000Z',
        mes: 'Hidden note about the barometer.',
        extra: {},
      },
    ]),
  );

  writeFileEnsureDir(
    path.join(outDir, 'chats', 'Bryn', 'Bryn - 2026-11-03@09h15m00s.jsonl'),
    formatJsonl([
      { chat_metadata: {}, user_name: 'Sage', character_name: 'Bryn' },
      {
        name: 'Bryn',
        is_user: false,
        is_system: false,
        send_date: '2026-11-03T09:15:00.000Z',
        mes: 'The new shoal survey is dry.',
        extra: {},
        swipe_id: 0,
        swipes: ['The new shoal survey is dry.'],
        swipe_info: [{ send_date: '2026-11-03T09:15:00.000Z', extra: {} }],
      },
      {
        name: 'Sage',
        is_user: true,
        is_system: false,
        send_date: '2026-11-03T09:16:00.000Z',
        mes: 'May I copy the headland contour?',
        extra: {},
      },
    ]),
  );

  writeFileEnsureDir(
    path.join(outDir, 'chats', 'MissingCharacter', 'MissingCharacter - 2026-11-04@18h00m00s.jsonl'),
    formatJsonl([
      { chat_metadata: {}, user_name: 'Rowan', character_name: 'MissingCharacter' },
      {
        name: 'MissingCharacter',
        is_user: false,
        is_system: false,
        send_date: '2026-11-04T18:00:00.000Z',
        mes: 'This character is absent from the characters directory.',
        extra: {},
        swipe_id: 0,
        swipes: ['This character is absent from the characters directory.'],
        swipe_info: [{ send_date: '2026-11-04T18:00:00.000Z', extra: {} }],
      },
    ]),
  );

  writeFileEnsureDir(
    path.join(outDir, 'group chats', 'harbor-council-2026-11-05.jsonl'),
    formatJsonl([
      { chat_metadata: {}, user_name: 'Rowan', is_group: true },
      {
        name: 'Alden',
        is_user: false,
        is_system: false,
        send_date: '2026-11-05T11:00:00.000Z',
        mes: 'Council is in session.',
        extra: {},
      },
      {
        name: 'Bryn',
        is_user: false,
        is_system: false,
        send_date: '2026-11-05T11:00:30.000Z',
        mes: 'Charts are spread on the table.',
        extra: {},
      },
    ]),
  );
}

function buildManifest() {
  return {
    sillyTavernVersion: '1.19.1',
    counts: {
      characters: 4,
      personas: 2,
      lorebooks: 2,
      presets: 2,
      regexSets: 1,
      regexScripts: 2,
      chats: 3,
      skippedGroupChats: 1,
      skippedOrphanChats: 1,
      skippedThemes: 1,
      skippedSettings: 1,
      skippedSecrets: 1,
    },
    markers: {
      proxyUrl: 'MARKER-ST-PROXY',
      proxyPassword: 'MARKER-ST-PROXY-PASSWORD',
      customUrl: 'MARKER-ST-CUSTOM-URL',
      customHeaders: 'MARKER-ST-CUSTOM-HEADER',
      customBody: 'MARKER-ST-CUSTOM-BODY',
      customExcludeBody: 'MARKER-ST-CUSTOM-EXCLUDE',
      secretKeyOpenAi: 'MARKER-ST-SECRET-OPENAI-KEY',
      secretKeyClaude: 'MARKER-ST-SECRET-CLAUDE-KEY',
    },
    presetWithSamplers: {
      file: 'OpenAI Settings/Voyager.json',
      temperature: 0.77,
      topP: 0.88,
      topK: 42,
      frequencyPenalty: 0.15,
      presencePenalty: 0.25,
      seed: 1234,
    },
    tags: {
      '1700000000001': 'Harbor',
      '1700000000002': 'Navigator',
      '1700000000003': 'Archive',
    },
    characterTags: {
      Alden: ['Harbor', 'lighthouse', 'Navigator'],
      Bryn: ['compass', 'Navigator'],
      Cael: ['archives', 'Archive'],
      Dara: ['atelier'],
    },
    lorebookTagFilters: [
      {
        file: 'worlds/HarborChronicles.json',
        comment: 'Harbor belltower',
        exclude: false,
        tagIds: ['1700000000001'],
        expectedTagNames: ['Harbor'],
      },
      {
        file: 'worlds/HarborChronicles.json',
        comment: 'Navigator sextant',
        exclude: false,
        tagIds: ['1700000000002'],
        expectedTagNames: ['Navigator'],
      },
      {
        file: 'worlds/HarborChronicles.json',
        comment: 'Restricted tide chart',
        exclude: true,
        tagIds: ['1700000000003'],
        expectedTagNames: ['Archive'],
      },
    ],
    chats: [
      {
        character: 'Alden',
        file: 'chats/Alden/Alden - 2026-11-01@10h00m00s.jsonl',
        messageCount: 3,
      },
      {
        character: 'Alden',
        file: 'chats/Alden/Alden - 2026-11-02@14h30m00s.jsonl',
        messageCount: 2,
      },
      {
        character: 'Bryn',
        file: 'chats/Bryn/Bryn - 2026-11-03@09h15m00s.jsonl',
        messageCount: 2,
      },
    ],
    skippedFiles: [
      'chats/MissingCharacter/MissingCharacter - 2026-11-04@18h00m00s.jsonl',
      'group chats/harbor-council-2026-11-05.jsonl',
      'groups/harbor-council.json',
      'themes/MidnightSlate.json',
      'secrets.json',
    ],
  };
}
