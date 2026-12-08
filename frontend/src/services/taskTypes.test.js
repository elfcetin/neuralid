// Çalıştırma: npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { taskTypeLabel } from './taskTypes.js';

test('yeni görev tiplerinin ekran adları', () => {
  assert.equal(taskTypeLabel('CODE_ENTRY'), 'Kod girişi');
  assert.equal(taskTypeLabel('TYPING'), 'Klavye testi');
  assert.equal(taskTypeLabel('MOUSE'), 'Fare testi');
});

test('diğer tipler olduğu gibi', () => {
  assert.equal(taskTypeLabel('LOGIC'), 'LOGIC');
});
