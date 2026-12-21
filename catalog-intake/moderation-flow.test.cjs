const { test } = require('node:test');
const assert = require('node:assert/strict');
const { generateKeyPairSync, sign, verify } = require('node:crypto');
const { readFileSync } = require('node:fs');
const vm = require('node:vm');
const { proposalColumns } = require('./Intake.js');
const { exportApproved } = require('./export-approved.cjs');
const { buildPublicCatalog } = require('./publish-catalog.cjs');

function moderatedFixture(proposal) {
  const values = [proposalColumns];
  const store = new Map([['CATALOG_SPREADSHEET_ID', 'local-test']]);
  const script = vm.createContext({
    PropertiesService: { getScriptProperties: () => ({
      getProperty: key => store.get(key), setProperty: (key, value) => store.set(key, value),
    }) },
    LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
    Sheets: { Spreadsheets: { Values: {
      get: () => ({ values: values.map(row => [row[0]]) }),
      append: (body, id, range, options) => {
        assert.equal(id, 'local-test');
        assert.equal(range, 'Proposals!A:L');
        assert.equal(options.valueInputOption, 'RAW');
        values.push(...body.values);
      },
    } } },
    ContentService: { MimeType: { JSON: 'json' }, createTextOutput: text => ({ setMimeType: () => JSON.parse(text) }) },
  });
  vm.runInContext(readFileSync(require.resolve('./Intake.js'), 'utf8'), script);
  const card = proposal ?? { id: '3f6edd03-b4e0-4765-86fe-56f925e36a96', name: 'Суп', unit: 'g',
    kcal: 70, protein: 2, fat: 1, carbs: 12, source: 'manual' };
  const submit = () => script.doPost({ postData: { contents: JSON.stringify(card) } });
  assert.deepEqual(submit(), { ok: true, id: card.id, duplicate: false });
  assert.deepEqual(submit(), { ok: true, id: card.id, duplicate: true });
  assert.equal(values.length, 2);
  assert.equal(values[1][2], 'pending');
  assert.equal(exportApproved({ values }).cards.length, 0);
  values[1][2] = 'rejected';
  assert.equal(exportApproved({ values }).cards.length, 0);
  values[1][2] = 'approved';
  const catalog = buildPublicCatalog(exportApproved({ values }), 2);
  assert.equal(catalog.cards.length, 1);
  assert.equal('source' in catalog.cards[0], false);
  values[1][proposalColumns.indexOf('kcal')] = 78;
  const corrected = buildPublicCatalog(exportApproved({ values }), 3);
  assert.deepEqual(corrected.cards, [{ ...catalog.cards[0], kcal: 78 }]);
  assert.equal(catalog.cards[0].kcal, 70);
  const bytes = Buffer.from(JSON.stringify(catalog) + '\n');
  const next = Buffer.from(JSON.stringify(corrected) + '\n');
  const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const signature = sign('sha256', bytes, privateKey);
  assert.ok(verify('sha256', bytes, publicKey, signature));
  const nextSignature = sign('sha256', next, privateKey);
  assert.ok(verify('sha256', next, publicKey, nextSignature));
  return { correctedCatalog: next.toString('base64'), correctedSignature: nextSignature.toString('base64'),
    moderatedCatalog: bytes.toString('base64'), moderationSignature: signature.toString('base64'),
    moderationKey: publicKey.export({ type: 'spki', format: 'der' }).toString('base64') };
}

if (require.main === module && process.argv[2] === '--fixture') {
  const proposal = process.argv[3] ? JSON.parse(readFileSync(process.argv[3], 'utf8')) : undefined;
  console.log(JSON.stringify(moderatedFixture(proposal)));
} else {
  test('only an approved submission reaches the signed Android fixture', () => { moderatedFixture(); });
}
