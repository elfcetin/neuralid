// @vitest-environment jsdom
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { keyDown, keyUp, paste, setVisibility, typeKeys } from '../test/domEvents.js';
import { captureEvents } from './captureEvents.js';

let root;
let events;
let stop;

const $ = (id) => document.getElementById(id);
const pairs = () => events.map((e) => [e.eventType, e.value]);

beforeEach(() => {
  document.body.innerHTML = `
    <div id="root">
      <input id="amount" data-nid-field="amount" data-nid-sensitive="" />
      <input id="description" data-nid-field="description" />
      <input id="unmarked" />
      <button id="menu-transfer">Gönder</button>
    </div>
    <input id="outside" data-nid-field="outside" />`;
  root = $('root');
  events = [];
  stop = captureEvents(root, { onInteraction: (e) => events.push(e) });
});

afterEach(() => {
  stop();
  vi.restoreAllMocks();
  delete document.visibilityState;
});

test('hassas alanda yalnızca kategori', () => {
  typeKeys($('amount'), 'Ş7,');
  keyDown($('amount'), 'Backspace');
  keyUp($('amount'), 'Backspace');

  expect(pairs()).toEqual([
    ['KEYSTROKE', 'LETTER'], ['KEY_UP', 'LETTER'],
    ['KEYSTROKE', 'DIGIT'], ['KEY_UP', 'DIGIT'],
    ['KEYSTROKE', 'PUNCTUATION'], ['KEY_UP', 'PUNCTUATION'],
    ['DELETION', null], ['KEY_UP', 'DELETION'],
  ]);
  expect(events.every((e) => Number.isInteger(e.timestamp))).toBe(true);
});

test('hassas olmayan alanda ham tuş; silme ve Shift dahil', () => {
  const el = $('description');
  keyDown(el, 'Shift');
  keyDown(el, 'A', { code: 'KeyA' });
  keyUp(el, 'Shift');
  keyUp(el, 'a', { code: 'KeyA' });
  keyDown(el, 'Backspace');
  keyUp(el, 'Backspace');

  expect(pairs()).toEqual([
    ['KEYSTROKE', 'Shift'], ['KEYSTROKE', 'A'], ['KEY_UP', 'Shift'], ['KEY_UP', 'A'],
    ['DELETION', null], ['KEY_UP', 'Backspace'],
  ]);
});

test('fiziksel tuş (code) yalnızca hassas olmayan alanda kaydedilir', () => {
  keyDown($('description'), '7', { code: 'Numpad7' });
  keyUp($('description'), '7', { code: 'Numpad7' });
  keyDown($('description'), 'Backspace', { code: 'Backspace' });
  keyDown($('amount'), '7', { code: 'Digit7' });
  keyUp($('amount'), '7', { code: 'Digit7' });

  expect(events.map((e) => [e.eventType, e.code])).toEqual([
    ['KEYSTROKE', 'Numpad7'], ['KEY_UP', 'Numpad7'], ['DELETION', 'Backspace'],
    ['KEYSTROKE', undefined], ['KEY_UP', undefined],
  ]);
  // Hassas alandaki olayda code alanı hiç yok
  expect(Object.keys(events[3])).not.toContain('code');
});

test('hassas alanda basılıp açıklamada bırakılan tuş ham olarak çıkmaz', () => {
  keyDown($('amount'), '7');
  keyDown($('amount'), 'Tab');
  keyUp($('description'), '7');
  keyUp($('description'), 'Tab');

  expect(pairs()).toEqual([
    ['KEYSTROKE', 'DIGIT'], ['KEYSTROKE', 'NAVIGATION'], ['KEY_UP', 'DIGIT'], ['KEY_UP', 'NAVIGATION'],
  ]);
});

test('işaretsiz alan, düğme ve root dışındaki tuşlar kaydedilmez; tekrarlar atlanır', () => {
  typeKeys($('unmarked'), 'x');
  typeKeys($('menu-transfer'), 'x');
  typeKeys($('outside'), 'x');
  keyDown($('amount'), '1', { repeat: true });
  expect(events).toEqual([]);

  // Alanda basılan Tab düğmede bırakılsa da KEY_UP'ı kaybolmaz
  keyDown($('amount'), 'Tab');
  keyUp($('menu-transfer'), 'Tab');
  expect(pairs()).toEqual([['KEYSTROKE', 'NAVIGATION'], ['KEY_UP', 'NAVIGATION']]);
});

test('FOCUS alan id\'sini verir; alan olmayan eleman olay üretmez', () => {
  $('amount').focus();
  $('menu-transfer').focus();
  $('description').focus();
  $('unmarked').focus();
  $('amount').focus();
  expect(pairs()).toEqual([['FOCUS', 'amount'], ['FOCUS', 'description'], ['FOCUS', 'amount']]);
});

test('PASTE yalnızca alan ve karakter sayısı taşır', () => {
  paste($('amount'), 'TR12GIZLI');
  paste($('description'), 'çok gizli 😀');
  paste($('unmarked'), 'gizli');

  expect(pairs()).toEqual([['PASTE', 'amount:9'], ['PASTE', 'description:11']]);
  expect(JSON.stringify(events)).not.toMatch(/gizli|TR12/i);
});

test('sekmeye dönüş bir kez FOCUS "page" üretir', () => {
  window.dispatchEvent(new Event('focus')); // ayrılmadan gelen focus sayılmaz
  expect(events).toEqual([]);

  // Sekme değişimi: blur + hidden, sonra visible + focus
  window.dispatchEvent(new Event('blur'));
  setVisibility('hidden');
  setVisibility('visible');
  window.dispatchEvent(new Event('focus'));
  expect(pairs()).toEqual([['FOCUS', 'page']]);

  // Başka pencere: sayfa görünür kalır, yalnızca blur/focus
  window.dispatchEvent(new Event('blur'));
  window.dispatchEvent(new Event('focus'));
  expect(pairs()).toEqual([['FOCUS', 'page'], ['FOCUS', 'page']]);
});

test('tıklama hedefin id\'sini, yoksa etiket adını verir; fare hareketi seyreltilir', () => {
  const now = vi.spyOn(performance, 'now');
  vi.spyOn(root, 'getBoundingClientRect').mockReturnValue({ left: 10, top: 20 });
  for (const [t, x] of [[1000, 30], [1050, 40], [1100, 50]]) {
    now.mockReturnValue(t);
    root.dispatchEvent(new MouseEvent('mousemove', { clientX: x, clientY: 60, bubbles: true }));
  }
  $('menu-transfer').click();
  root.removeAttribute('id');
  root.click();
  expect(pairs()).toEqual([
    ['MOUSE_MOVE', '20,40'], ['MOUSE_MOVE', '40,40'], ['MOUSE_CLICK', 'menu-transfer'], ['MOUSE_CLICK', 'DIV'],
  ]);
});

test('dinleme bırakılınca olay gelmez', () => {
  stop();
  typeKeys($('amount'), '1');
  $('amount').focus();
  window.dispatchEvent(new Event('blur'));
  window.dispatchEvent(new Event('focus'));
  expect(events).toEqual([]);
});
