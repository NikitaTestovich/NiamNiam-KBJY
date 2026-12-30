const { readFileSync, writeFileSync } = require('node:fs');
const { proposalColumns, validateCard, validateBarcodes } = require('./Intake.js');

function exportApproved({ values }) {
  if (!Array.isArray(values) || !Array.isArray(values[0]) ||
      ![12, 13].includes(values[0].length) ||
      values[0].some((column, index) => proposalColumns[index] !== column)) {
    throw new Error('Unexpected proposal headers');
  }
  const ids = new Set();
  const seen = new Set();
  const cards = [];
  for (const [index, row] of values.slice(1).entries()) {
    if (row[2] !== 'approved') continue;
    const [id, , , name, unit, kcal, protein, fat, carbs, source, ingredients, cookedGrams] = row;
    try {
      const card = { id, name, unit, kcal, protein, fat, carbs, source };
      if (row.length > values[0].length) throw new Error('Unexpected columns');
      if (row.length === 13 && row[12] !== '') {
        if (typeof row[12] !== 'string') throw new Error('Invalid barcode cell');
        card.barcodes = JSON.parse(row[12]);
        validateBarcodes(card.barcodes, seen);
      }
      if (source === 'recipe') {
        card.ingredients = JSON.parse(ingredients);
        card.cookedGrams = cookedGrams;
      }
      validateCard(card);
      if (ids.has(id)) throw new Error('Duplicate proposal');
      ids.add(id);
      cards.push(card);
    } catch (error) {
      throw new Error(`Invalid approved proposal at row ${index + 2}`, { cause: error });
    }
  }
  return { schemaVersion: cards.some(card => card.barcodes) ? 2 : 1, cards };
}

if (require.main === module) {
  const [, , input, output] = process.argv;
  if (!input || !output) throw new Error('Usage: node export-approved.cjs <sheet-values.json> <approved-cards.json>');
  const result = exportApproved(JSON.parse(readFileSync(input, 'utf8')));
  writeFileSync(output, `${JSON.stringify(result, null, 2)}\n`, { flag: 'wx' });
}

module.exports = { exportApproved };
