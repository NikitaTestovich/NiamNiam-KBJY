const test = require('node:test');
const assert = require('node:assert/strict');
const { exportApproved } = require('./export-approved.cjs');
const { proposalColumns } = require('./Intake.js');

const approved = ['e0dffbac-337d-431e-8164-b68fd264abee', '2026-11-22', 'approved',
  'Борщ', 'g', 56, 2, 3, 6, 'manual'];

test('exports only approved cards and omits moderation metadata', () => {
  const result = exportApproved({ values: [proposalColumns, ['ignored', '', 'pending'], approved, ['ignored', '', 'rejected']] });
  assert.deepEqual(result, { schemaVersion: 1, cards: [{ id: approved[0], name: 'Борщ', unit: 'g',
    kcal: 56, protein: 2, fat: 3, carbs: 6, source: 'manual' }] });
});

test('old sheets work and GTIN aliases cannot be assigned twice', () => {
  const legacy = exportApproved({ values: [proposalColumns.slice(0, 12), approved] });
  assert.equal(legacy.schemaVersion, 1);
  const row = [...approved, '', '', '["0797589001046"]'];
  const other = [...row];
  other[0] = '3f6edd03-b4e0-4765-86fe-56f925e36a96';
  other[12] = '["797589001046"]';
  assert.throws(() => exportApproved({ values: [proposalColumns, row, other] }), /row 3/);
  assert.throws(() => exportApproved({ values: [proposalColumns.slice(0, 12), row] }), /row 2/);
  other[2] = 'rejected';
  const result = exportApproved({ values: [proposalColumns, row, other] });
  assert.equal(result.schemaVersion, 2);
  assert.deepEqual(result.cards[0].barcodes, ['0797589001046']);
});

test('refuses duplicate approved IDs and invalid nutrition', () => {
  assert.throws(() => exportApproved({ values: [proposalColumns, approved, approved] }), /row 3/);
  const invalid = [...approved];
  invalid[5] = '56';
  assert.throws(() => exportApproved({ values: [proposalColumns, invalid] }), /row 2/);
});
