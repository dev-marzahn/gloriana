import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { cleanDir, copyDir } from './lib/binary.mjs';
import { writeBulk500Bundle } from './lib/bulk-500.mjs';
import { writeSearchCorpusBundle } from './lib/search-corpus.mjs';
import { buildSillyTavernDataFixture } from './lib/sillytavern.mjs';
import { buildTavoExportsFixture } from './lib/tavo.mjs';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..', '..');
const COMMITTED_ROOT = path.join(
  REPO_ROOT,
  'sharedLogic',
  'src',
  'jvmTest',
  'resources',
  'importSearchFixtures',
);

function updateCommitted() {
  buildSillyTavernDataFixture(path.join(COMMITTED_ROOT, 'sillytavern-data'));
  buildTavoExportsFixture(path.join(COMMITTED_ROOT, 'tavo-exports'));
}

function generateOut(outDir) {
  const resolved = path.resolve(outDir);
  cleanDir(resolved);
  copyDir(path.join(COMMITTED_ROOT, 'sillytavern-data'), path.join(resolved, 'sillytavern-data'));
  copyDir(path.join(COMMITTED_ROOT, 'tavo-exports'), path.join(resolved, 'tavo-exports'));
  writeSearchCorpusBundle(COMMITTED_ROOT, path.join(resolved, 'search-corpus'));
  writeBulk500Bundle(COMMITTED_ROOT, path.join(resolved, 'bulk-500'));
}

function main() {
  const args = process.argv.slice(2);
  if (args.includes('--update-committed')) {
    updateCommitted();
    process.stdout.write(`Updated committed fixtures in ${COMMITTED_ROOT}\n`);
    return;
  }
  const outIdx = args.indexOf('--out');
  if (outIdx !== -1 && args[outIdx + 1]) {
    generateOut(args[outIdx + 1]);
    process.stdout.write(`Generated fixtures in ${path.resolve(args[outIdx + 1])}\n`);
    return;
  }
  process.stderr.write('Usage: node generate.mjs --out <dir> | --update-committed\n');
  process.exit(1);
}

main();
