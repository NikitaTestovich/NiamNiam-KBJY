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
      get: (_, range) => ({ values: range === 'Proposals!A1:M1' ? [proposalColumns] : values.map(row => [row[0]]) }),
      append: (body, id, range, options) => {
        assert.equal(id, 'local-test');
        assert.equal(range, card.barcodes?.length ? 'Proposals!A:M' : 'Proposals!A:L');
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
  const approved = exportApproved({ values });
  const catalog = buildPublicCatalog(approved, 2);
  const v2 = buildPublicCatalog(approved, 2, 2);
  assert.deepEqual(v2.cards[0], { ...catalog.cards[0], barcodes: card.barcodes ?? [] });
  assert.equal('barcodes' in catalog.cards[0], false);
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
  const bytesV2 = Buffer.from(JSON.stringify(v2) + '\n');
  const signatureV2 = sign('sha256', bytesV2, privateKey);
  assert.ok(verify('sha256', bytesV2, publicKey, signatureV2));
  assert.equal(verify('sha256', bytesV2, publicKey, signature), false);
  const extra = card.barcodes?.length ? { catalogV2: bytesV2.toString('base64'), signatureV2: signatureV2.toString('base64') } : {};
  return { ...extra,
    correctedCatalog: next.toString('base64'), correctedSignature: nextSignature.toString('base64'),
    moderatedCatalog: bytes.toString('base64'), moderationSignature: signature.toString('base64'),
    moderationKey: publicKey.export({ type: 'spki', format: 'der' }).toString('base64') };
}

if (require.main === module && process.argv[2] === '--fixture') {
  const proposal = process.argv[3] ? JSON.parse(readFileSync(process.argv[3], 'utf8')) : undefined;
  console.log(JSON.stringify(moderatedFixture(proposal)));
} else {
  test('only an approved submission reaches the signed Android fixture', () => { moderatedFixture(); });
  test('one approved sheet produces independently signed legacy and barcode catalogs', () => {
    moderatedFixture({ id: '3f6edd03-b4e0-4765-86fe-56f925e36a96', name: 'Суп', unit: 'g',
      kcal: 70, protein: 2, fat: 1, carbs: 12, source: 'manual', barcodes: ['0797589001046'] });
  });
}
