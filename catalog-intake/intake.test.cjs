const { test } = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');

const context = vm.createContext({});
vm.runInContext(fs.readFileSync(require.resolve('./Intake.js'), 'utf8'), context);
const id = 'f07b4c5d-f6d1-47e4-bf79-00e2a72936e5';
const valid = { id, name: 'Борщ', unit: 'g', kcal: 65,
  protein: 3, fat: 4, carbs: 4, source: 'manual' };

test('only product numbers with valid checksums are accepted for non-recipes', () => {
  for (const barcodes of [null, '96385074', [96385074], ['00000000'], ['96385075'], ['https://example.org'],
    ['010460123456789321ABC'], ['96385074', '00000096385074'], Array(9).fill('96385074')]) {
    assert.throws(() => context.validateSubmission(JSON.stringify({ ...valid, barcodes })));
  }
  const barcodes = ['96385074', '0797589001046', '10012345000017'];
  context.validateSubmission(JSON.stringify({ ...valid, barcodes }));
  assert.throws(() => context.validateSubmission(JSON.stringify({ ...valid, barcodes,
    source: 'recipe', cookedGrams: 50, ingredients: [{ name: 'x', unit: 'g', amount: 50 }] })));
});

test('rejects unknown fields, invalid enum values and invalid nutrition', () => {
  for (const patch of [{ status: 'approved' }, { diary: [] }, { protein: -1 }, { kcal: '65' }, { unit: 'kg' }]) {
    assert.throws(() => context.validateSubmission(JSON.stringify({ ...valid, ...patch })));
  }
});

test('accepts the old Android payload without storing its invite field', () => {
  const name = '=Текст карточки';
  const invite = 'a'.repeat(32);
  let row;
  const result = context.receiveSubmission(JSON.stringify({ ...valid, name, invite }), {
    now: () => '2026-11-22T12:00:00Z',
    appendOnce: (_, value) => { row = value; return true; },
  });
  assert.equal(result.ok, true);
  assert.equal(row[2], 'pending');
  assert.equal(row[3], name);
  assert.equal(row.includes(invite), false);
});

test('a duplicate submission is acknowledged without a second row', () => {
  const rows = new Map();
  const deps = { now: () => '2026-11-22T12:00:00Z',
    appendOnce(key, row) { if (rows.has(key)) return false; rows.set(key, row); return true; } };
  context.receiveSubmission(JSON.stringify(valid), deps);
  const second = context.receiveSubmission(JSON.stringify(valid), deps);
  assert.equal(second.duplicate, true);
  assert.equal(rows.size, 1);
});

test('Apps Script accepts a card without an invite and writes literal values with RAW mode', () => {
  let append;
  Object.assign(context, {
    PropertiesService: { getScriptProperties: () => ({ setProperty() {}, getProperty: key => key === 'CATALOG_SPREADSHEET_ID' ? 'test-sheet' : null }) },
    LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
    Sheets: { Spreadsheets: { Values: {
      get: () => ({ values: [['id']] }), append: (body, sheet, range, options) => { append = { body, sheet, range, options }; },
    } } },
    ContentService: { MimeType: { JSON: 0 }, createTextOutput: result => ({ setMimeType: () => result }) },
  });
  const result = context.doPost({ postData: { contents: JSON.stringify({ ...valid, name: '=Текст карточки' }) } });
  assert.equal(JSON.parse(result).ok, true);
  assert.equal(append.options.valueInputOption, 'RAW');
  assert.equal(append.range, 'Proposals!A:L');
  assert.equal(append.body.values[0][3], '=Текст карточки');
});

test('rolling minute and UTC day caps survive new calls', () => {
  const state = new Map();
  const properties = { getProperty: key => state.get(key), setProperty: (key, value) => state.set(key, value) };
  const start = Date.UTC(2026, 11, 12);
  for (let i = 0; i < 10; i++) context.reserveSubmission(properties, start);
  assert.throws(() => context.reserveSubmission(properties, start + 59999), /rate_limited/);
  for (let i = 1; i <= 190; i++) context.reserveSubmission(properties, start + i * 60000);
  assert.throws(() => context.reserveSubmission(properties, start + 191 * 60000), /rate_limited/);
  context.reserveSubmission(properties, start + 86400000);
});

test('paused intake does not access Sheets', () => {
  context.PropertiesService = { getScriptProperties: () => ({ getProperty: () => 'true' }) };
  context.ContentService = { MimeType: { JSON: 0 }, createTextOutput: result => ({ setMimeType: () => result }) };
  assert.equal(JSON.parse(context.doPost({})).error, 'paused');
});

test('full queue acknowledges existing IDs without accepting more rows', () => {
  context.PropertiesService = { getScriptProperties: () => ({ getProperty: k => k === 'CATALOG_SPREADSHEET_ID' ? 'sheet' : null }) };
  context.LockService = { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) };
  const rows = [['id'], [id], ...Array(4999).fill(['other'])];
  context.Sheets = { Spreadsheets: { Values: { get: () => ({ values: rows }) } } };
  context.ContentService = { MimeType: { JSON: 0 }, createTextOutput: result => ({ setMimeType: () => result }) };
  const post = card => JSON.parse(context.doPost({ postData: { contents: JSON.stringify(card) } }));
  assert.equal(post(valid).duplicate, true);
  assert.equal(post({ ...valid, id: '3f6edd03-b4e0-4765-86fe-56f925e36a96' }).error, 'paused');
});
