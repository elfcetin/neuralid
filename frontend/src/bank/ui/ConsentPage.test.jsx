// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, test, vi } from 'vitest';
import ConsentPage from './ConsentPage';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let root;
let container;

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  window.sessionStorage.clear();
});

test('onay ekranında Türkçe Q notu ve isteğe bağlı fare/trackpad seçimi', async () => {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  const onAccept = vi.fn();
  await act(async () => root.render(<ConsentPage onAccept={onAccept} />));

  expect(container.textContent).toContain('Bu çalışma Türkçe Q klavye gerektirir.');
  expect(container.textContent).toContain('Fare mi, trackpad mi kullanıyorsunuz?');
  expect(container.textContent).toContain('Her oturumda aynı cihazı kullanın.');

  await act(async () => container.querySelector('#consent-device-mouse').click());
  expect(window.sessionStorage.getItem('neuralid.inputDevice')).toBe('mouse');
  expect(container.querySelector('#consent-device-mouse').checked).toBe(true);
});

test('renk görme güçlüğü: Stroop atlama seçimi onayla birlikte iletilir (varsayılan kapalı)', async () => {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  const onAccept = vi.fn();
  await act(async () => root.render(<ConsentPage onAccept={onAccept} />));
  const skip = container.querySelector('#consent-skip-stroop');
  expect(container.textContent).toContain('Renk görme güçlüğüm var, Stroop testini atla');
  expect(skip.checked).toBe(false);

  const code = container.querySelector('#actor-code');
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(code, 'P07');
    code.dispatchEvent(new Event('input', { bubbles: true }));
  });
  await act(async () => skip.click());
  await act(async () => container.querySelector('#consent-checkbox').click());
  await act(async () => container.querySelector('button[type="submit"]').click());
  expect(onAccept).toHaveBeenCalledWith({ actorCode: 'P07', consentGiven: true, skipStroop: true });
});
