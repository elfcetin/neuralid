// DOM testleri için yardımcılar: tarayıcının göndereceği olayları taklit eder
export function codeOf(key) {
  return /^[a-z]$/i.test(key) ? `Key${key.toUpperCase()}` : /^\d$/.test(key) ? `Digit${key}` : key;
}

export function keyDown(el, key, init = {}) {
  el.dispatchEvent(new KeyboardEvent('keydown', { key, code: codeOf(key), bubbles: true, ...init }));
}

export function keyUp(el, key, init = {}) {
  el.dispatchEvent(new KeyboardEvent('keyup', { key, code: codeOf(key), bubbles: true, ...init }));
}

export function typeKeys(el, text) {
  for (const key of text) {
    keyDown(el, key);
    keyUp(el, key);
  }
}

export function paste(el, text) {
  const event = new Event('paste', { bubbles: true });
  Object.defineProperty(event, 'clipboardData', { value: { getData: () => text } });
  el.dispatchEvent(event);
}

export function setVisibility(state) {
  Object.defineProperty(document, 'visibilityState', { value: state, configurable: true });
  document.dispatchEvent(new Event('visibilitychange'));
}
