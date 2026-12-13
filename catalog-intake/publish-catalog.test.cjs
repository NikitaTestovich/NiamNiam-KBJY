const test = require('node:test');
const assert = require('node:assert/strict');
const { buildPublicCatalog } = require('./publish-catalog.cjs');

const recipe = {
  id: '3f6edd03-b4e0-4765-86fe-56f925e36a96',
  name: ' Фасолевый суп ', unit: 'g', kcal: 70, protein: 2, fat: 1, carbs: 12,
  source: 'recipe', cookedGrams: 500, ingredients: [{ name: 'Фасоль', unit: 'g', amount: 100 }],
};

test('only publishes public fields for approved recipes', () => {
  const result = buildPublicCatalog({ schemaVersion: 1, cards: [recipe] }, 2);
  assert.deepEqual(result, { schemaVersion: 1, revision: 2, cards: [
    { id: recipe.id, name: 'Фасолевый суп', unit: 'g', kcal: 70, protein: 2, fat: 1, carbs: 12 },
  ] });
});

test('requires imported format, a positive integer revision and unique validated IDs', () => {
  assert.throws(() => buildPublicCatalog({ schemaVersion: 2, cards: [] }, 1));
  assert.throws(() => buildPublicCatalog({ schemaVersion: 1, cards: [] }, 1.5));
  assert.throws(() => buildPublicCatalog({ schemaVersion: 1, cards: [recipe, recipe] }, 2));
  assert.throws(() => buildPublicCatalog({ schemaVersion: 1, cards: [{ ...recipe, kcal: '70' }] }, 2));
});

test('shipped catalog is signed with the public key in the Android app', () => {
  const { readFileSync } = require('node:fs');
  const { join } = require('node:path');
  const { createPublicKey, verify } = require('node:crypto');
  const read = path => readFileSync(join(__dirname, '..', path));
  const catalog = read('catalog/public-catalog.json');
  const signature = Buffer.from(read('catalog/public-catalog.json.sig').toString().trim(), 'base64');
  const key = createPublicKey({
    key: Buffer.from(read('android/app/src/main/assets/catalog-public-key.txt').toString().trim(), 'base64'),
    type: 'spki', format: 'der',
  });
  assert.equal(verify('sha256', catalog, key, signature), true);
  assert.equal(verify('sha256', Buffer.concat([catalog, Buffer.from(' ')]), key, signature), false);
});
