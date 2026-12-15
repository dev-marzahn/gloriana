import path from 'node:path';
import {
  buildCardPng,
  cleanDir,
  writeFileEnsureDir,
  writeJson,
} from './binary.mjs';
import {
  baseCardV3,
  basePreset,
  worldInfoEntry,
} from './formats.mjs';

export function buildTavoExportsFixture(outDir) {
  cleanDir(outDir);

  const characterCard = baseCardV3({
    name: 'Corwin',
    creator: 'tavo-export',
    description: 'Ferryman of the saltmarsh channel.',
    tags: ['saltmarsh', 'ferry'],
  });
  writeFileEnsureDir(path.join(outDir, 'character-corwin.png'), buildCardPng(71, characterCard, 'ccv3'));

  const lorebook = {
    name: 'Saltmarsh Almanac',
    entries: {
      '0': worldInfoEntry(0, {
        key: ['causeway'],
        comment: 'Tidal causeway',
        content: 'The stone causeway is dry for four hours at low tide.',
      }),
    },
  };
  writeJson(path.join(outDir, 'lorebook-saltmarsh.json'), lorebook);

  const preset = basePreset({
    temperature: 0.72,
    topP: 0.91,
    seed: 99,
  });
  writeJson(path.join(outDir, 'preset-compass.json'), preset);

  const regex = {
    id: 'tavo-regex-01',
    scriptName: 'Trim stage whispers',
    findRegex: '/\\(\\((.*?)\\)\\)/g',
    replaceString: '($1)',
    trimStrings: [],
    placement: [2],
    disabled: false,
    markdownOnly: true,
    promptOnly: false,
    runOnEdit: false,
    substituteRegex: 0,
    minDepth: null,
    maxDepth: null,
  };
  writeJson(path.join(outDir, 'regex-lantern-trim.json'), regex);

  const otherKind = {
    tavoThemeVersion: 1,
    themeName: 'Coastal Dusk',
    accentHex: '#336699',
  };
  writeJson(path.join(outDir, 'other-theme.json'), otherKind);

  const manifest = {
    counts: {
      characters: 1,
      lorebooks: 1,
      presets: 1,
      regexSets: 1,
      skipped: 1,
    },
    files: [
      { file: 'character-corwin.png', kind: 'character', name: 'Corwin' },
      { file: 'lorebook-saltmarsh.json', kind: 'lorebook', name: 'Saltmarsh Almanac' },
      { file: 'preset-compass.json', kind: 'preset', name: 'preset-compass' },
      { file: 'regex-lantern-trim.json', kind: 'regex', name: 'Trim stage whispers' },
      { file: 'other-theme.json', kind: 'skipped', name: 'other-theme.json' },
    ],
  };
  writeJson(path.join(outDir, 'manifest.json'), manifest);
}
