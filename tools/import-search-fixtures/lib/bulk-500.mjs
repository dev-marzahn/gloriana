import path from 'node:path';
import {
  buildZip,
  readJson,
  writeFileEnsureDir,
  writeJson,
} from './binary.mjs';
import { baseCardV3 } from './formats.mjs';

const BULK_NAME_PREFIX = 'Bulk Character ';
const BULK_CREATOR_PREFIX = 'bulk-creator-';

function buildBulk500Zip(manifest) {
  const entries = [];
  for (let i = 1; i <= manifest.count; i++) {
    const padded = String(i).padStart(3, '0');
    const card = baseCardV3({
      name: `${BULK_NAME_PREFIX}${padded}`,
      creator: `${BULK_CREATOR_PREFIX}${padded}`,
      description: `Bulk import character card ${padded}.`,
      tags: ['bulk', i % 2 === 0 ? 'batch-a' : 'batch-b'],
    });
    entries.push({
      name: `bulk-${padded}.json`,
      data: JSON.stringify(card),
    });
  }
  return buildZip(entries);
}

export function writeBulk500Bundle(committedRoot, outDir) {
  const manifest = readJson(path.join(committedRoot, 'bulk-500', 'manifest.json'));
  writeJson(path.join(outDir, 'manifest.json'), manifest);
  writeFileEnsureDir(path.join(outDir, manifest.zipFileName), buildBulk500Zip(manifest));
}
