// Çalıştırma: npm test
import { test } from 'vitest';
import assert from 'node:assert/strict';
import { Mode, Screen, modeFromSearch, riskLevel, routeAfterSegment, routeAfterTransfer, segmentForScreen } from './flow.js';

test('?demo=1 demo modu, başka her şey veri toplama', () => {
  assert.equal(modeFromSearch('?demo=1'), Mode.DEMO);
  assert.equal(modeFromSearch('?demo=1&mock=block'), Mode.DEMO);
  assert.equal(modeFromSearch(''), Mode.COLLECTION);
  assert.equal(modeFromSearch('?demo=0'), Mode.COLLECTION);
  assert.equal(modeFromSearch('?demo=true'), Mode.COLLECTION);
});

test('segment sırası: giriş → ana sayfa → transfer', () => {
  assert.deepEqual(routeAfterSegment('LOGIN', 'ALLOW', Mode.DEMO), { screen: Screen.DASHBOARD });
  assert.deepEqual(routeAfterSegment('DASHBOARD', 'ALLOW', Mode.DEMO), { screen: Screen.TRANSFER });
  assert.throws(() => routeAfterSegment('TRANSFER', 'ALLOW', Mode.DEMO));
});

test('demo: transferden önce STEP_UP ve BLOCK SMS doğrulamasına gider, sonra sıradaki ekrana', () => {
  for (const action of ['STEP_UP', 'BLOCK']) {
    assert.deepEqual(routeAfterSegment('LOGIN', action, Mode.DEMO), { screen: Screen.STEP_UP, then: Screen.DASHBOARD });
    assert.deepEqual(routeAfterSegment('DASHBOARD', action, Mode.DEMO), { screen: Screen.STEP_UP, then: Screen.TRANSFER });
  }
});

test('veri toplama: karar ne olursa olsun akış kesilmez', () => {
  for (const action of ['ALLOW', 'STEP_UP', 'BLOCK']) {
    assert.deepEqual(routeAfterSegment('LOGIN', action, Mode.COLLECTION), { screen: Screen.DASHBOARD });
    assert.deepEqual(routeAfterSegment('DASHBOARD', action, Mode.COLLECTION), { screen: Screen.TRANSFER });
  }
  for (const status of ['COMPLETED', 'PENDING_STEP_UP', 'BLOCKED']) {
    assert.deepEqual(routeAfterTransfer(status, Mode.COLLECTION), { screen: Screen.DONE });
  }
});

test('demo: transfer sonucu', () => {
  assert.deepEqual(routeAfterTransfer('COMPLETED', Mode.DEMO), { screen: Screen.DONE });
  assert.deepEqual(routeAfterTransfer('PENDING_STEP_UP', Mode.DEMO), { screen: Screen.STEP_UP, then: Screen.DONE });
  assert.deepEqual(routeAfterTransfer('BLOCKED', Mode.DEMO), { screen: Screen.BLOCKED });
});

test('yalnızca ana sayfa ve transfer ekranı segment açar', () => {
  assert.equal(segmentForScreen(Screen.DASHBOARD), 'DASHBOARD');
  assert.equal(segmentForScreen(Screen.TRANSFER), 'TRANSFER');
  for (const screen of [Screen.CONSENT, Screen.LOGIN, Screen.REGISTER, Screen.STEP_UP, Screen.BLOCKED, Screen.DONE]) {
    assert.equal(segmentForScreen(screen), null);
  }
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
