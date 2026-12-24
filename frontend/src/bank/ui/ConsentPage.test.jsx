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
  window.localStorage.clear();
});

async function render(onAccept = vi.fn()) {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  await act(async () => root.render(<ConsentPage onAccept={onAccept} />));
  return onAccept;
}

const $ = (sel) => container.querySelector(sel);
const submitButton = () => $('button[type="submit"]');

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

  await act(async () => container.querySelector('#consent-kind-returning').click());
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

test('ilk kez katılana kod üretilir; "not aldım" ve onay olmadan devam edilmez; kod tarayıcıda hatırlanır', async () => {
  const onAccept = await render();
  expect($('#consent-kind-new').checked).toBe(true);
  expect($('#actor-code')).toBeNull();
  const shown = $('[data-testid="new-code"]').textContent;
  expect(shown).toMatch(/^NID-[A-Z0-9]{5}$/);
  expect(container.textContent).toContain('en az 5 oturumdan');

  await act(async () => $('#consent-checkbox').click());
  expect(submitButton().disabled).toBe(true);       // kod not alınmadı
  await act(async () => $('#consent-code-noted').click());
  expect(submitButton().disabled).toBe(false);
  await act(async () => submitButton().click());
  expect(onAccept).toHaveBeenCalledWith({ actorCode: shown, consentGiven: true, skipStroop: false });
  expect(window.localStorage.getItem('neuralid-participant-code')).toBe(shown);
});

test('başka kod oluşturulunca "not aldım" yeniden istenir', async () => {
  await render();
  const first = $('[data-testid="new-code"]').textContent;
  await act(async () => $('#consent-code-noted').click());
  const again = [...container.querySelectorAll('button')].find((b) => b.textContent === 'Başka kod oluştur');
  await act(async () => again.click());
  expect($('[data-testid="new-code"]').textContent).not.toBe(first);
  expect($('#consent-code-noted').checked).toBe(false);
});

test('daha önce katılan: bu tarayıcıdaki kod hazır gelir', async () => {
  window.localStorage.setItem('neuralid-participant-code', 'NID-ABCDE');
  const onAccept = await render();
  expect($('#consent-kind-returning').checked).toBe(true);
  expect($('#actor-code').value).toBe('NID-ABCDE');
  await act(async () => $('#consent-checkbox').click());
  await act(async () => submitButton().click());
  expect(onAccept).toHaveBeenCalledWith({ actorCode: 'NID-ABCDE', consentGiven: true, skipStroop: false });
});

test('gizlilik: toplanan ek bilgiler, saklama ve silme hakkı onamda yazılı', async () => {
  await render();
  const text = container.textContent;
  expect(text).toContain('ekran boyutu');
  expect(text).toContain('Proje bittiğinde katılımcı kodları rastgele numaralarla değiştirilir');
  expect(text).toContain('Verilerinizin silinmesini istiyorsanız');
});
