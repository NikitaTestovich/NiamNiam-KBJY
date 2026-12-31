const { existsSync, readFileSync, writeFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { validateCard, validateBarcodes } = require('./Intake.js');

function buildPublicCatalog(approved, revision, schemaVersion = 1) {
  if (!Number.isSafeInteger(revision) || revision <= 0) throw new Error('Invalid catalog revision');
  if (![1, 2].includes(schemaVersion) || ![1, 2].includes(approved.schemaVersion) ||
      !Array.isArray(approved.cards) || approved.cards.length > 5000) {
    throw new Error('Invalid approved catalog');
  }
  const ids = new Set();
  const seen = new Set();
  const cards = approved.cards.map(card => {
    validateCard(card);
    const { id, name, unit, kcal, protein, fat, carbs } = card;
    if (ids.has(id)) throw new Error('Duplicate approved proposal');
    ids.add(id);
    if (approved.schemaVersion === 1 && 'barcodes' in card) throw new Error('Unexpected v1 barcodes');
    const barcodes = card.barcodes ?? [];
    validateBarcodes(barcodes, seen);
    const result = { id, name: name.trim(), unit, kcal, protein, fat, carbs };
    if (schemaVersion === 2) result.barcodes = barcodes;
    return result;
  });
  return { schemaVersion, revision, cards };
}

if (require.main === module) {
  const [, , input, revision, output, outputV2] = process.argv;
  if (!input || !revision || !output) {
    throw new Error('Usage: node publish-catalog.cjs <approved-cards.json> <revision> <new-public-catalog.json> [new-public-catalog-v2.json]');
  }
  const approved = JSON.parse(readFileSync(input, 'utf8'));
  if (approved.schemaVersion === 2 && !outputV2) throw new Error('Missing v2 output');
  if (outputV2 && resolve(output).toLowerCase() === resolve(outputV2).toLowerCase()) {
    throw new Error('Catalogs require separate output paths');
  }
  const files = [output, outputV2].filter(Boolean).map((path, i) => {
    const payload = JSON.stringify(buildPublicCatalog(approved, Number(revision), i + 1)) + '\n';
    if (Buffer.byteLength(payload) > 2_000_000) throw new Error('Catalog is too large');
    return { path, payload };
  });
  if (files.some(file => existsSync(file.path))) throw new Error('Output already exists');
  for (const { path, payload } of files) writeFileSync(path, payload, { flag: 'wx' });
}

module.exports = { buildPublicCatalog };
