import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import {
  crc32,
  readJson,
  writeJson,
} from './binary.mjs';
import { baseCardV3 } from './formats.mjs';

const BULK_NAME_PREFIX = 'Bulk Character ';
const BULK_CREATOR_PREFIX = 'bulk-creator-';
const PNG_SIGNATURE = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const PNG_WIDTH = 450;
const PNG_HEIGHT = 450;
const SCANLINE_BYTES = 1 + PNG_WIDTH * 3;
const RAW_IMAGE_BYTES = SCANLINE_BYTES * PNG_HEIGHT;
const IEND_CHUNK = pngChunk('IEND', Buffer.alloc(0));
const SHARED_IHDR_CHUNK = (() => {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(PNG_WIDTH, 0);
  ihdr.writeUInt32BE(PNG_HEIGHT, 4);
  ihdr[8] = 8;
  ihdr[9] = 2;
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;
  return pngChunk('IHDR', ihdr);
})();

function pngChunk(type, data) {
  const typeBytes = Buffer.from(type, 'ascii');
  const length = Buffer.alloc(4);
  length.writeUInt32BE(data.length, 0);
  const crcInput = Buffer.concat([typeBytes, data]);
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(crcInput), 0);
  return Buffer.concat([length, typeBytes, data, crcBuf]);
}

function buildLargeCardPng(seed, cardObj, rawBuffer) {
  let state = (seed * 2654435761 + 1) >>> 0;
  for (let y = 0; y < PNG_HEIGHT; y++) {
    const rowStart = y * SCANLINE_BYTES;
    rawBuffer[rowStart] = 0;
    let offset = rowStart + 1;
    const rowEnd = rowStart + SCANLINE_BYTES;
    while (offset + 4 <= rowEnd) {
      state ^= state << 13;
      state ^= state >>> 17;
      state ^= state << 5;
      rawBuffer.writeUInt32LE(state >>> 0, offset);
      offset += 4;
    }
    while (offset < rowEnd) {
      state ^= state << 13;
      state ^= state >>> 17;
      state ^= state << 5;
      rawBuffer[offset++] = state & 0xff;
    }
  }
  const encoded = Buffer.from(JSON.stringify(cardObj), 'utf8').toString('base64');
  const textPayload = Buffer.concat([
    Buffer.from('ccv3', 'latin1'),
    Buffer.from([0]),
    Buffer.from(encoded, 'latin1'),
  ]);
  const idat = zlib.deflateSync(rawBuffer, { level: 0 });
  return Buffer.concat([
    PNG_SIGNATURE,
    SHARED_IHDR_CHUNK,
    pngChunk('tEXt', textPayload),
    pngChunk('IDAT', idat),
    IEND_CHUNK,
  ]);
}

function writeBulk500ZipFile(manifest, outPath) {
  fs.mkdirSync(path.dirname(outPath), { recursive: true });
  const fd = fs.openSync(outPath, 'w');
  const centralParts = [];
  const rawBuffer = Buffer.alloc(RAW_IMAGE_BYTES);
  const dosTime = 0x0000;
  const dosDate = 0x5961;
  let offset = 0;

  try {
    for (let i = 1; i <= manifest.count; i++) {
      const padded = String(i).padStart(3, '0');
      const card = baseCardV3({
        name: `${BULK_NAME_PREFIX}${padded}`,
        creator: `${BULK_CREATOR_PREFIX}${padded}`,
        description: `Bulk import character card ${padded}.`,
        tags: ['bulk', i % 2 === 0 ? 'batch-a' : 'batch-b'],
      });
      const entryName = `bulk-${padded}.png`;
      const nameBytes = Buffer.from(entryName, 'utf8');
      const data = buildLargeCardPng(i, card, rawBuffer);
      const crc = crc32(data);

      const localHeader = Buffer.alloc(30);
      localHeader.writeUInt32LE(0x04034b50, 0);
      localHeader.writeUInt16LE(20, 4);
      localHeader.writeUInt16LE(0x0800, 6);
      localHeader.writeUInt16LE(0, 8);
      localHeader.writeUInt16LE(dosTime, 10);
      localHeader.writeUInt16LE(dosDate, 12);
      localHeader.writeUInt32LE(crc, 14);
      localHeader.writeUInt32LE(data.length, 18);
      localHeader.writeUInt32LE(data.length, 22);
      localHeader.writeUInt16LE(nameBytes.length, 26);
      localHeader.writeUInt16LE(0, 28);

      fs.writeSync(fd, localHeader);
      fs.writeSync(fd, nameBytes);
      fs.writeSync(fd, data);

      const centralHeader = Buffer.alloc(46);
      centralHeader.writeUInt32LE(0x02014b50, 0);
      centralHeader.writeUInt16LE(20, 4);
      centralHeader.writeUInt16LE(20, 6);
      centralHeader.writeUInt16LE(0x0800, 8);
      centralHeader.writeUInt16LE(0, 10);
      centralHeader.writeUInt16LE(dosTime, 12);
      centralHeader.writeUInt16LE(dosDate, 14);
      centralHeader.writeUInt32LE(crc, 16);
      centralHeader.writeUInt32LE(data.length, 20);
      centralHeader.writeUInt32LE(data.length, 24);
      centralHeader.writeUInt16LE(nameBytes.length, 28);
      centralHeader.writeUInt16LE(0, 30);
      centralHeader.writeUInt16LE(0, 32);
      centralHeader.writeUInt16LE(0, 34);
      centralHeader.writeUInt16LE(0, 36);
      centralHeader.writeUInt32LE(0, 38);
      centralHeader.writeUInt32LE(offset, 42);
      centralParts.push(centralHeader, nameBytes);

      offset += localHeader.length + nameBytes.length + data.length;
    }

    const centralBuffer = Buffer.concat(centralParts);
    const eocd = Buffer.alloc(22);
    eocd.writeUInt32LE(0x06054b50, 0);
    eocd.writeUInt16LE(0, 4);
    eocd.writeUInt16LE(0, 6);
    eocd.writeUInt16LE(manifest.count, 8);
    eocd.writeUInt16LE(manifest.count, 10);
    eocd.writeUInt32LE(centralBuffer.length, 12);
    eocd.writeUInt32LE(offset, 16);
    eocd.writeUInt16LE(0, 20);

    fs.writeSync(fd, centralBuffer);
    fs.writeSync(fd, eocd);
  } finally {
    fs.closeSync(fd);
  }
}

export function writeBulk500Bundle(committedRoot, outDir) {
  const manifest = readJson(path.join(committedRoot, 'bulk-500', 'manifest.json'));
  writeJson(path.join(outDir, 'manifest.json'), manifest);
  writeBulk500ZipFile(manifest, path.join(outDir, manifest.zipFileName));
}
