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
