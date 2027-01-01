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
  assert.throws(() => buildPublicCatalog({ schemaVersion: 3, cards: [] }, 1));
  assert.throws(() => buildPublicCatalog({ schemaVersion: 1, cards: [] }, 1.5));
  assert.throws(() => buildPublicCatalog({ schemaVersion: 1, cards: [recipe, recipe] }, 2));
  assert.throws(() => buildPublicCatalog({ schemaVersion: 1, cards: [{ ...recipe, kcal: '70' }] }, 2));
});

test('paired CLI export keeps the same revision and never overwrites an existing file', t => {
  const { mkdtempSync, writeFileSync, readFileSync, rmSync, existsSync } = require('node:fs');
  const { tmpdir } = require('node:os');
  const { join } = require('node:path');
  const { spawnSync } = require('node:child_process');
  const dir = mkdtempSync(join(tmpdir(), 'niamniam-export-'));
  t.after(() => rmSync(dir, { recursive: true }));
  const paths = ['input.json', 'v1.json', 'v2.json'].map(name => join(dir, name));
  const [input, legacy, current] = paths;
  const { ingredients, cookedGrams, ...card } = recipe;
  writeFileSync(input, JSON.stringify({ schemaVersion: 2,
    cards: [{ ...card, source: 'manual', barcodes: ['0797589001046'] }] }));
  const run = (...outputs) => spawnSync(process.execPath, [
    require.resolve('./publish-catalog.cjs'), input, '7', ...outputs,
  ]).status;
  assert.notEqual(run(legacy), 0);
  assert.notEqual(run(legacy, legacy), 0);
  assert.equal(existsSync(legacy), false);
  assert.equal(run(legacy, current), 0);
  const v1 = JSON.parse(readFileSync(legacy));
  const v2 = JSON.parse(readFileSync(current));
  assert.equal(v1.schemaVersion, 1);
  assert.equal(v2.schemaVersion, 2);
  assert.equal(v1.revision, v2.revision);
  assert.equal('barcodes' in v1.cards[0], false);
  assert.deepEqual(v2.cards[0], { ...v1.cards[0], barcodes: ['0797589001046'] });
  assert.notEqual(run(legacy, current), 0);
});

test('shipped catalog is signed with the public key in the Android app', () => {
  const { readFileSync } = require('node:fs');
  const { join } = require('node:path');
  const { createPublicKey, verify } = require('node:crypto');
  const read = path => readFileSync(join(__dirname, '..', path));
  const key = createPublicKey({
    key: Buffer.from(read('android/app/src/main/assets/catalog-public-key.txt').toString().trim(), 'base64'),
    type: 'spki', format: 'der',
  });
  for (const path of ['catalog/public-catalog.json', 'catalog/public-catalog-v2.json']) {
    const catalog = read(path);
    const signature = Buffer.from(read(path + '.sig').toString().trim(), 'base64');
    assert.equal(verify('sha256', catalog, key, signature), true, path);
    assert.equal(verify('sha256', Buffer.concat([catalog, Buffer.from(' ')]), key, signature), false);
  }
});

test('both publication formats reject unreviewed external source types', () => {
  const { ingredients, cookedGrams, ...card } = recipe;
  for (const schemaVersion of [1, 2]) {
    const publish = source => buildPublicCatalog({ schemaVersion, cards: [{ ...card, source }] }, 3, schemaVersion);
    for (const source of ['manual', 'label']) assert.equal(publish(source).cards.length, 1);
    for (const source of ['USDA_FNDDS', 'Open Food Facts', 'BLS', 'CoFID', undefined]) {
      assert.throws(() => publish(source));
    }
  }
});
