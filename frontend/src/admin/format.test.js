import { expect, test } from 'vitest';
import { deviceLabel, formatDateTime, formatScore, genuineLabel, segmentLabel, sessionStatusLabel, shortId } from './format.js';

test('kimlik ilk 8 karakterle kısaltılır', () => {
  expect(shortId('9b1e2f3a-0000-4000-8000-000000000001')).toBe('9b1e2f3a…');
  expect(shortId('abc')).toBe('abc');
  expect(shortId(null)).toBe('—');
});

test('tarih İstanbul saatiyle, skor sabit basamakla yazılır', () => {
  expect(formatDateTime('2026-12-16T10:02:11Z')).toBe('16.12.2026 13:02:11');
  expect(formatDateTime(null)).toBe('—');
  expect(formatDateTime('dün')).toBe('—');
  expect(formatScore(3.14159)).toBe('3.14');
  expect(formatScore(null)).toBe('—');
});

test('genuine etiketi', () => {
  expect(genuineLabel(true)).toBe('Gerçek kullanıcı');
  expect(genuineLabel(false)).toBe('Saldırgan');
});

test('cihaz: seçim, ekran ve DPR; fare testi yoksa çizgi', () => {
  expect(deviceLabel({ inputDevice: 'trackpad', screenWidth: 1440, screenHeight: 900, devicePixelRatio: 2 }))
    .toBe('Trackpad · ekran 1440×900 · DPR 2');
  expect(deviceLabel({ inputDevice: 'mouse', devicePixelRatio: 1.25 })).toBe('Fare · DPR 1,25');
  expect(deviceLabel({ inputDevice: null })).toBe('—');
  expect(deviceLabel(undefined)).toBe('—');
});

test('fare testlerinin segment adları', () => {
  expect(segmentLabel('MOUSE_TARGET')).toBe('Hedef tıklama');
  expect(segmentLabel('MOUSE_SLIDER')).toBe('Slider');
  expect(segmentLabel('MOUSE_TRACE')).toBe('Çizgi takibi');
  expect(segmentLabel('DIGIT_CODE')).toBe('Kod girişi');
  expect(segmentLabel('STROOP')).toBe('Stroop');
});

test('oturum durumu: sunucu durdurduysa ya da DEMO son kararı BLOCK ise "Engellendi"', () => {
  expect(sessionStatusLabel({ status: 'BLOCKED', mode: 'DEMO', finalAction: 'STEP_UP' })).toBe('Engellendi');
  expect(sessionStatusLabel({ status: 'ACTIVE', mode: 'DEMO', finalAction: 'BLOCK' })).toBe('Engellendi');
  expect(sessionStatusLabel({ status: 'COMPLETED', mode: 'DEMO', finalAction: 'BLOCK' })).toBe('Engellendi');
  expect(sessionStatusLabel({ status: 'ACTIVE', mode: 'COLLECTION', finalAction: 'BLOCK' })).toBe('Açık');
  expect(sessionStatusLabel({ status: 'ACTIVE', mode: 'DEMO', finalAction: 'ALLOW' })).toBe('Açık');
});
