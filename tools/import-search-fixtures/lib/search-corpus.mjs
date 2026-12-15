import path from 'node:path';
import {
  buildSyntheticPng,
  buildZip,
  cleanDir,
  readJson,
  writeFileEnsureDir,
  writeJson,
} from './binary.mjs';
import { baseCardV3, worldInfoEntry } from './formats.mjs';

const FILLER_NAME_PREFIX = 'Archive Figure ';
const FILLER_CREATOR_PREFIX = 'synthetic-author-';
const FILLER_CJK_EVERY = 40;
const FILLER_CJK_SUFFIX = '・記録';
const FILLER_CHAT_TITLE_PREFIX = 'Synthetic Session ';
const FILLER_CHAT_SUMMARY_PREFIX = 'Summary record for session ';
const FILLER_CHAT_WITHOUT_SUMMARY_EVERY = 10;
const FILLER_CHAT_WITHOUT_SUMMARY_THRESHOLD = 3;
const FILLER_CHAT_BASE_EPOCH_MS = 1761000000000;
const FILLER_CHAT_STEP_MS = 60000;

function fillerCharacterName(index) {
  const padded = String(index).padStart(4, '0');
  const isCjk = index % FILLER_CJK_EVERY === 0;
  return `${FILLER_NAME_PREFIX}${padded}${isCjk ? FILLER_CJK_SUFFIX : ''}`;
}

function embeddedLorebook(name, content) {
  return {
    name,
    entries: [{ keys: [name.toLowerCase()], content }],
  };
}

function buildSearchCorpusCharactersZip(manifest) {
  const entries = [];
  for (let i = 0; i < manifest.spotlightCharacters.length; i++) {
    const ch = manifest.spotlightCharacters[i];
    const book = ch.embeddedLorebook
      ? embeddedLorebook(ch.embeddedLorebook, `Lore for ${ch.name}.`)
      : undefined;
    const card = baseCardV3({
      name: ch.name,
      creator: ch.creator,
      description: ch.description,
      creatorNotes: ch.creatorNotes,
      tags: ch.tags,
      characterBook: book,
    });
    entries.push({
      name: `spotlight-${String(i + 1).padStart(2, '0')}.json`,
      data: JSON.stringify(card),
    });
  }

  const fillerBookSpec = manifest.fillerEmbeddedLorebook;
  for (let i = 1; i <= manifest.counts.fillerCharacters; i++) {
    const padded = String(i).padStart(4, '0');
    const name = fillerCharacterName(i);
    const creator = `${FILLER_CREATOR_PREFIX}${padded}`;
    const hasBook = i % fillerBookSpec.every === 0;
    const book = hasBook
      ? embeddedLorebook(`${fillerBookSpec.namePrefix}${padded}`, `${fillerBookSpec.contentPrefix}${padded}.`)
      : undefined;
    const card = baseCardV3({
      name,
      creator,
      description: `Synthetic character description number ${padded}.`,
      creatorNotes: `Synthetic creator note number ${padded}.`,
      tags: [i % 2 === 0 ? 'corpus-even' : 'corpus-odd'],
      characterBook: book,
    });
    entries.push({
      name: `filler-${padded}.json`,
      data: JSON.stringify(card),
    });
  }

  return buildZip(entries);
}

function buildSearchCorpusSillyTavernDir(outDir, manifest) {
  cleanDir(outDir);
  const personasMap = {};
  const personaDescriptions = {};
  for (let i = 0; i < manifest.personas.length; i++) {
    const p = manifest.personas[i];
    writeFileEnsureDir(path.join(outDir, 'User Avatars', p.avatarFile), buildSyntheticPng(100 + i));
    personasMap[p.avatarFile] = p.name;
    personaDescriptions[p.avatarFile] = {
      description: p.description,
      position: 0,
      depth: 2,
      role: 0,
      lorebook: '',
      title: p.title,
    };
  }

  for (const lb of manifest.lorebooks) {
    writeJson(path.join(outDir, 'worlds', lb.file), {
      name: lb.name,
      entries: {
        '0': worldInfoEntry(0, {
          key: [lb.key],
          comment: lb.name,
          content: lb.content,
        }),
      },
    });
  }

  writeJson(path.join(outDir, 'settings.json'), {
    firstRun: false,
    username: manifest.personas[0].name,
    user_avatar: manifest.personas[0].avatarFile,
    power_user: {
      personas: personasMap,
      persona_descriptions: personaDescriptions,
      default_persona: manifest.personas[0].avatarFile,
    },
    tags: [],
    tag_map: {},
    extension_settings: { regex: [] },
  });
}

function buildSearchCorpusChats(manifest) {
  const chats = manifest.spotlightChats.map((c) => ({ ...c }));
  for (let i = 1; i <= manifest.counts.fillerChats; i++) {
    const padded = String(i).padStart(4, '0');
    const charIndex = ((i - 1) % manifest.counts.fillerCharacters) + 1;
    const hasSummary = (i - 1) % FILLER_CHAT_WITHOUT_SUMMARY_EVERY >= FILLER_CHAT_WITHOUT_SUMMARY_THRESHOLD;
    chats.push({
      title: `${FILLER_CHAT_TITLE_PREFIX}${padded}`,
      character: fillerCharacterName(charIndex),
      summary: hasSummary ? `${FILLER_CHAT_SUMMARY_PREFIX}${padded}.` : null,
      lastMessageEpochMs: FILLER_CHAT_BASE_EPOCH_MS + i * FILLER_CHAT_STEP_MS,
    });
  }
  return chats;
}

export function writeSearchCorpusBundle(committedRoot, outDir) {
  const manifest = readJson(path.join(committedRoot, 'search-corpus', 'manifest.json'));
  writeJson(path.join(outDir, 'manifest.json'), manifest);
  writeFileEnsureDir(path.join(outDir, 'characters.zip'), buildSearchCorpusCharactersZip(manifest));
  buildSearchCorpusSillyTavernDir(path.join(outDir, 'sillytavern-data'), manifest);
  writeJson(path.join(outDir, 'chats.json'), buildSearchCorpusChats(manifest));
}
