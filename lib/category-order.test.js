import test from 'node:test';
import assert from 'node:assert/strict';
import { mergeCategoryOrder } from './category-order.js';

test('a full list is taken as given', () => {
  assert.deepEqual(mergeCategoryOrder([1, 2, 3], [3, 1, 2]), [3, 1, 2]);
});
test('unknown ids, duplicates and junk are dropped', () => {
  assert.deepEqual(mergeCategoryOrder([1, 2, 3], [3, 99, 3, 'x', null, -4, 1.5, '2']), [3, 2, 1]);
});
test('categories missing from a stale list keep their relative order, after the listed ones', () => {
  assert.deepEqual(mergeCategoryOrder([1, 2, 3, 4], [4, 2]), [4, 2, 1, 3]);
});
test('an empty or invalid request leaves the current order', () => {
  assert.deepEqual(mergeCategoryOrder([5, 6], []), [5, 6]);
  assert.deepEqual(mergeCategoryOrder([5, 6], undefined), [5, 6]);
});
