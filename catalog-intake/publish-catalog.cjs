const { readFileSync, writeFileSync } = require('node:fs');
const { validateCard } = require('./Intake.js');

function buildPublicCatalog(approved, revision) {
  if (!Number.isSafeInteger(revision) || revision <= 0) throw new Error('Invalid catalog revision');
  if (approved.schemaVersion !== 1 || !Array.isArray(approved.cards) || approved.cards.length > 5000) {
    throw new Error('Invalid approved catalog');
  }
  const ids = new Set();
  const cards = approved.cards.map(card => {
    validateCard(card);
    const { id, name, unit, kcal, protein, fat, carbs } = card;
    if (ids.has(id)) throw new Error('Duplicate approved proposal');
    ids.add(id);
    return { id, name: name.trim(), unit, kcal, protein, fat, carbs };
  });
  return { schemaVersion: 1, revision, cards };
}

if (require.main === module) {
  const [, , input, revision, output] = process.argv;
  if (!input || !revision || !output) {
    throw new Error('Usage: node publish-catalog.cjs <approved-cards.json> <revision> <new-public-catalog.json>');
  }
  const approved = JSON.parse(readFileSync(input, 'utf8'));
  const payload = JSON.stringify(buildPublicCatalog(approved, Number(revision))) + '\n';
  if (Buffer.byteLength(payload) > 2_000_000) throw new Error('Catalog is too large');
  writeFileSync(output, payload, { flag: 'wx' });
}

module.exports = { buildPublicCatalog };
