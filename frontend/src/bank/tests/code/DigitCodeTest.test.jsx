// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { Logger } from '../../../logging/Logger';
import { keyDown, keyUp } from '../../../test/domEvents';
import DigitCodeTest from './DigitCodeTest';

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
  await act(async () => root.render(<DigitCodeTest index={2} total={7} busy={false} {...props} />));
}

const button = (label) => [...container.querySelectorAll('button')].find((b) => b.textContent === label);
const input = () => container.querySelector('#code');
const target = () => container.querySelector('[data-testid="code-target"]').textContent;

function setValue(el, value) {
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, value);
  el.dispatchEvent(new Event('input', { bubbles: true }));
}

async function type(digits) {
  await act(async () => {
    const el = input();
    for (const d of digits) {
      keyDown(el, d);
      setValue(el, el.value + d);
      keyUp(el, d);
    }
  });
}

async function enter() {
  await act(async () => {
    keyDown(input(), 'Enter');
    keyUp(input(), 'Enter');
  });
}

test('kod sırayla gösterilir; yanlış kod yeniden istenir, doğrusu sıradakine geçer; tuşlar ham kaydedilir', async () => {
  const onComplete = vi.fn();
  await render({ content: '736431 215208', onComplete });
  expect(container.textContent).toContain('Test 2/7');
  await act(async () => button('Başla').click());
  expect(document.activeElement).toBe(input());
  expect(input().hasAttribute('data-nid-sensitive')).toBe(false);
  expect(events).toContainEqual(expect.objectContaining({ eventType: 'FOCUS', value: 'code' }));
  expect(target()).toBe('736431');
  expect(button('Devam').disabled).toBe(true);

  await type('736432');
  await enter();
  expect(container.textContent).toContain('Kod eşleşmedi');
  expect(input().value).toBe('');
  expect(target()).toBe('736431');

  await type('736431');
  await enter();
  expect(target()).toBe('215208');
  expect(container.textContent).toContain('Kod 2/2');

  await type('2152089');          // yedinci rakam alana girmez
  expect(input().value).toBe('215208');
  await enter();
  expect(container.textContent).toContain('Tamamlandı');
  expect(button('Devam').disabled).toBe(false);
  const keys = events.filter((e) => e.eventType === 'KEYSTROKE').map((e) => e.value);
  expect(keys.slice(0, 7)).toEqual(['7', '3', '6', '4', '3', '2', 'Enter']);
  await act(async () => button('Devam').click());
  expect(onComplete).toHaveBeenCalledTimes(1);
});

test('sayı tuş takımı engellenir, uyarı gösterilir; basış code ile kaydedilir', async () => {
  await render({ content: '736431', onComplete: vi.fn() });
  expect(container.textContent).toContain('Üst sıradaki rakam tuşlarını kullanın');
  await act(async () => button('Başla').click());

  let blocked;
  await act(async () => {
    blocked = new KeyboardEvent('keydown', { key: '7', code: 'Numpad7', bubbles: true, cancelable: true });
    input().dispatchEvent(blocked);
    keyUp(input(), '7', { code: 'Numpad7' });
  });
  expect(blocked.defaultPrevented).toBe(true);
  expect(container.querySelector('#code-feedback').dataset.feedback).toBe('numpad');
  expect(container.textContent).toContain('Sayı tuş takımı kapalı');
  expect(events).toContainEqual(expect.objectContaining({ eventType: 'KEYSTROKE', value: '7', code: 'Numpad7' }));

  // NumpadEnter da gönderim yapmaz
  await type('736431');
  await act(async () => input().dispatchEvent(new KeyboardEvent('keydown',
    { key: 'Enter', code: 'NumpadEnter', bubbles: true, cancelable: true })));
  expect(target()).toBe('736431');
  await enter();
  expect(container.textContent).toContain('Tamamlandı');
  // Üst sıradaki rakamlar Digit kodlarıyla
  expect(events).toContainEqual(expect.objectContaining({ eventType: 'KEYSTROKE', value: '3', code: 'Digit3' }));
});

test('kodlar gelmezse akış kilitlenmez', async () => {
  await render({ content: null, onComplete: vi.fn() });
  await act(async () => button('Başla').click());
  expect(container.querySelector('[role="alert"]').textContent).toContain('sunucudan gelmedi');
  expect(button('Devam').disabled).toBe(false);
});
