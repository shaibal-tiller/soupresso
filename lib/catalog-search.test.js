import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeForSearch, withinOneEdit, cleanAliases, matchScore, searchCatalog, findExactItem } from './catalog-search.js';

const flour = { id: 1, name: 'AP Flour (Moyda)', name_bn: 'ময়দা', aliases: ['moida', 'maida', 'flour'] };
const parsley = { id: 2, name: 'Parsley', name_bn: 'ধনে পাতা', aliases: ['dhonia', 'dhuni', 'coriander leaf'] };
const seed = { id: 3, name: 'Coriander Seed', name_bn: 'ধনে', aliases: ['dhone'] };
const oil = { id: 4, name: 'Cooking Oil', name_bn: 'রান্নার তেল', aliases: ['tel'] };
const oat = { id: 5, name: 'Oat', aliases: [] };
const catalog = [flour, parsley, seed, oil, oat];

test('normalizeForSearch ignores case, spaces and punctuation', () => {
  assert.equal(normalizeForSearch('AP Flour (Moyda)'), 'apflourmoyda');
  assert.equal(normalizeForSearch(' Ginger-Garlic  Paste '), 'gingergarlicpaste');
  assert.equal(normalizeForSearch(null), '');
});

test('withinOneEdit: substitution, insertion, deletion — but not two edits', () => {
  assert.ok(withinOneEdit('moida', 'moyda'));
  assert.ok(withinOneEdit('maida', 'moida'));
  assert.ok(withinOneEdit('tomato', 'tomatoe'));
  assert.ok(withinOneEdit('mashroom', 'mushroom'));
  assert.ok(!withinOneEdit('moida', 'moooda'));
  assert.ok(!withinOneEdit('abc', 'xyz'));
});

test('an alias finds the item', () => {
  assert.deepEqual(searchCatalog(catalog, 'moida').map((i) => i.id), [1]);
  assert.deepEqual(searchCatalog(catalog, 'maida').map((i) => i.id), [1]);
  assert.deepEqual(searchCatalog(catalog, 'dhuni').map((i) => i.id), [2]);
  assert.deepEqual(searchCatalog(catalog, 'tel').map((i) => i.id), [4]);
});

test('the Bangla name still works', () => {
  assert.deepEqual(searchCatalog(catalog, 'ময়দা').map((i) => i.id), [1]);
});

test('a one-letter typo is forgiven on words of 4+ letters', () => {
  assert.deepEqual(searchCatalog(catalog, 'moyda').map((i) => i.id), [1]);   // name has "Moyda", alias "moida"
  assert.deepEqual(searchCatalog(catalog, 'parsly').map((i) => i.id), [2]);
  assert.deepEqual(searchCatalog(catalog, 'dhonea').map((i) => i.id), [2, 3]); // one edit from "dhonia" and from "dhone"
});

test('short words are not fuzzed', () => {
  assert.deepEqual(searchCatalog(catalog, 'oit').map((i) => i.id), []);       // "oat" is 3 letters
  assert.deepEqual(searchCatalog(catalog, 'oat').map((i) => i.id), [5]);
});

test('ranking: an exact alias beats a typo-match', () => {
  assert.deepEqual(searchCatalog(catalog, 'dhone').map((i) => i.id), [3]);     // "dhonia" is two edits away
  const near = [{ id: 7, name: 'Dhonia leaf', aliases: [] }, { id: 8, name: 'X', aliases: ['dhonie'] }];
  assert.deepEqual(searchCatalog([near[1], near[0]], 'dhonia').map((i) => i.id), [7, 8]); // exact word in the name first, typo on an alias after
});

test('several words may be spread over name and aliases', () => {
  assert.deepEqual(searchCatalog(catalog, 'moida flour').map((i) => i.id), [1]);
  assert.deepEqual(searchCatalog(catalog, 'coriander leaf').map((i) => i.id), [2]); // Coriander Seed has no "leaf"
});

test('empty term matches nothing', () => {
  assert.equal(matchScore(flour, '   '), 0);
  assert.deepEqual(searchCatalog(catalog, ''), []);
});

test('items without aliases (column not migrated yet) still search by name', () => {
  assert.deepEqual(searchCatalog([{ id: 9, name: 'Onion' }], 'onio').map((i) => i.id), [9]);
});

test('findExactItem matches name, Bangla name and alias, ignoring case/spaces', () => {
  assert.equal(findExactItem(catalog, 'MOIDA').id, 1);
  assert.equal(findExactItem(catalog, 'ap flour moyda').id, 1);
  assert.equal(findExactItem(catalog, 'ধনে পাতা').id, 2);
  assert.equal(findExactItem(catalog, 'moy'), null);
});

test('cleanAliases trims, dedupes, drops blanks and accepts a comma list', () => {
  assert.deepEqual(cleanAliases('moida, Maida ,, MOIDA, ময়দা'), ['moida', 'Maida', 'ময়দা']);
  assert.deepEqual(cleanAliases(['a', ' a ', 'b']), ['a', 'b']);
  assert.deepEqual(cleanAliases(null), []);
  assert.equal(cleanAliases(Array.from({ length: 30 }, (_, i) => 'x' + i)).length, 20);
  assert.equal(cleanAliases('y'.repeat(100))[0].length, 60);
});
