// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { Logger } from '../../logging/Logger';
import { keyDown, keyUp, paste } from '../../test/domEvents';
import ParagraphTest from './ParagraphTest';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let root;
let container;
let events;

beforeEach(() => {
  events = [];
  vi.spyOn(Logger.getInstance(), 'onInteraction').mockImplementation((e) => events.push(e));
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.restoreAllMocks();
});

async function render(props) {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  await act(async () => root.render(<ParagraphTest index={1} total={2} busy={false} {...props} />));
}

const button = (label) => [...container.querySelectorAll('button')].find((b) => b.textContent === label);
const input = () => container.querySelector('#paragraph');

function setValue(el, value) {
  Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set.call(el, value);
  el.dispatchEvent(new Event('input', { bubbles: true }));
}

async function type(text) {
  await act(async () => {
    const el = input();
    for (const key of text) {
      keyDown(el, key);
      setValue(el, el.value + key);
      keyUp(el, key);
    }
  });
}

test('talimattan sonra paragraf ve alan görünür; alan odaklanır ve FOCUS yazılır', async () => {
  await render({ content: 'Kuş uçtu.', onComplete: vi.fn() });
  expect(container.textContent).toContain('Test 1/2');
  expect(input()).toBeNull();

  await act(async () => button('Başla').click());
  expect(container.querySelector('[data-testid="paragraph-target"]').textContent).toBe('Kuş uçtu.');
  expect(document.activeElement).toBe(input());
  expect(input().hasAttribute('data-nid-sensitive')).toBe(false);
  expect(events).toContainEqual(expect.objectContaining({ eventType: 'FOCUS', value: 'paragraph' }));
});

test('tuşların kendisi kaydedilir; "Devam" paragraf bitince açılır', async () => {
  const onComplete = vi.fn();
  await render({ content: 'Kuş uçtu.', onComplete });
  await act(async () => button('Başla').click());
  expect(button('Devam').disabled).toBe(true);

  await type('Kuş uç');
  expect(events.filter((e) => e.eventType === 'KEYSTROKE').map((e) => e.value)).toEqual(['K', 'u', 'ş', ' ', 'u', 'ç']);
  expect(button('Devam').disabled).toBe(true);
  expect(container.textContent).toContain('6/9 karakter');

  await type('tı.'); // son harf yanlış: hata engellemez
  expect(container.textContent).toContain('9/9 karakter');
  expect(container.textContent).toContain('1 farklı karakter');
  await act(async () => button('Devam').click());
  expect(onComplete).toHaveBeenCalledTimes(1);
});

test('yapıştırma alana girmez ama kaydedilir', async () => {
  await render({ content: 'Kuş uçtu.', onComplete: vi.fn() });
  await act(async () => button('Başla').click());
  await act(async () => paste(input(), 'Kuş uçtu.'));
  expect(events).toContainEqual(expect.objectContaining({ eventType: 'PASTE', value: 'paragraph:9' }));
  expect(input().value).toBe('');
});

test('metin gelmezse akış kilitlenmez', async () => {
  await render({ content: null, onComplete: vi.fn() });
  await act(async () => button('Başla').click());
  expect(container.querySelector('[role="alert"]').textContent).toContain('sunucudan gelmedi');
  expect(button('Devam').disabled).toBe(false);
});

test('talimatta Türkçe Q klavye notu var', async () => {
  await render({ content: 'Kuş uçtu.', onComplete: vi.fn() });
  expect(container.textContent).toContain('Bu test Türkçe Q klavye gerektirir.');
});

test('"Devam" yalnızca metnin sonunda açılır; doğruluk yeterliyse uyarı yok', async () => {
  await render({ content: 'abcdefghij', onComplete: vi.fn() });
  await act(async () => button('Başla').click());
  await type('abcdefghi');                       // %90 uzunluk: henüz kapalı
  expect(button('Devam').disabled).toBe(true);
  await type('x');                               // sona gelindi, doğruluk %90
  expect(button('Devam').disabled).toBe(false);
  expect(button('Baştan yaz')).toBeUndefined();
  expect(container.querySelector('.paragraph-retry')).toBeNull();
});

test('doğruluk %80 altındaysa nazik uyarı ve bir kez "Baştan yaz"; işaret kaydedilir', async () => {
  const onComplete = vi.fn();
  await render({ content: 'abcdefghij', onComplete });
  await act(async () => button('Başla').click());
  await type('abcdefgxyz');                      // %70
  expect(container.querySelector('.paragraph-retry').textContent).toContain('%70');
  expect(button('Devam').disabled).toBe(false);  // zorunlu değil

  events.length = 0;
  await act(async () => button('Baştan yaz').click());
  expect(input().value).toBe('');
  expect(document.activeElement).toBe(input());
  const focus = events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value);
  expect(focus).toEqual(['paragraph-reset', 'paragraph']);
  expect(button('Devam').disabled).toBe(true);

  await type('abxxxxxxxx');                      // yine düşük: ikinci kez önerilmez
  expect(button('Baştan yaz')).toBeUndefined();
  await act(async () => button('Devam').click());
  expect(onComplete).toHaveBeenCalledTimes(1);
});

