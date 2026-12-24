// Çalıştırma: npm test
import { expect, test } from 'vitest';
import assert from 'node:assert/strict';
import { ACTION_LABELS, Mode, Screen, modeFromSearch, nextTest, reasonText, riskLevel, routeAfterSegment, segmentLabel } from './flow.js';

test('?demo=1 demo modu, başka her şey veri toplama', () => {
  assert.equal(modeFromSearch('?demo=1'), Mode.DEMO);
  assert.equal(modeFromSearch('?demo=1&mock=block'), Mode.DEMO);
  assert.equal(modeFromSearch(''), Mode.COLLECTION);
  assert.equal(modeFromSearch('?demo=0'), Mode.COLLECTION);
  assert.equal(modeFromSearch('?demo=true'), Mode.COLLECTION);
});

test('sıradaki test: listede tamamlananlardan sonraki, bitince null', () => {
  assert.equal(nextTest([], 0), null);
  assert.equal(nextTest(['A', 'B'], 0), 'A');
  assert.equal(nextTest(['A', 'B'], 1), 'B');
  assert.equal(nextTest(['A', 'B'], 2), null);
});

test('her segmentten sonra test listesine dönülür; karar akışı kesmez', () => {
  for (const mode of [Mode.COLLECTION, Mode.DEMO]) {
    for (const action of ['ALLOW', 'STEP_UP', 'BLOCK', undefined]) {
      for (const finished of [false, true]) {
        assert.deepEqual(routeAfterSegment(action, { mode, stepUpEnabled: false, finished }), { screen: Screen.TESTS });
      }
    }
  }
});

test('SMS yalnızca demo + sunucuda açık + sırada test varken araya girer', () => {
  const on = { mode: Mode.DEMO, stepUpEnabled: true, finished: false };
  for (const action of ['STEP_UP', 'BLOCK']) {
    assert.deepEqual(routeAfterSegment(action, on), { screen: Screen.STEP_UP, then: Screen.TESTS });
    assert.deepEqual(routeAfterSegment(action, { ...on, finished: true }), { screen: Screen.TESTS });
    assert.deepEqual(routeAfterSegment(action, { ...on, mode: Mode.COLLECTION }), { screen: Screen.TESTS });
  }
  assert.deepEqual(routeAfterSegment('ALLOW', on), { screen: Screen.TESTS });
});

test('demo sonuç adları', () => {
  assert.deepEqual({ ...ACTION_LABELS }, { ALLOW: 'Kimlik doğrulandı', STEP_UP: 'Şüpheli', BLOCK: 'Reddedildi' });
});

test('segment adı; bilinmeyen test adıyla gösterilir', () => {
  assert.equal(segmentLabel('LOGIN'), 'Giriş');
  assert.equal(segmentLabel('TRANSFER'), 'Transfer (eski)');
  assert.equal(segmentLabel('NEW_TEST'), 'NEW_TEST');
});

test('risk bantları sunucunun eşiklerinde değişir', () => {
  const level = (score, stepUpAt = 500, blockAt = 800) => riskLevel({ score, stepUpAt, blockAt });
  assert.equal(riskLevel(null), null);
  assert.equal(level(null), null);
  assert.equal(level(0), 'low');
  assert.equal(level(499), 'low');
  assert.equal(level(500), 'medium');
  assert.equal(level(799), 'medium');
  assert.equal(level(800), 'high');
  assert.equal(level(400, 300, 400), 'high');
});

test('reasonText: İngilizce arayüzde textEn, yoksa Türkçe metin', () => {
  const both = { text: 'Giriş: Şifre yazılmadı, yapıştırıldı', textEn: 'Sign-in: The password was pasted, not typed' };
  const old = { text: 'Giriş: Şifre yazılmadı, yapıştırıldı' };
  expect(reasonText(both, 'en')).toBe(both.textEn);
  expect(reasonText(both, 'tr')).toBe(both.text);
  expect(reasonText(both)).toBe(both.text);
  expect(reasonText(old, 'en')).toBe(old.text);
});
