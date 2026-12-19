// Katılımcının işaretçi cihazı seçimi (fare / trackpad). Onay ekranında ya da ilk fare testinin talimatında
// seçilir; sekme açık kaldıkça hatırlanır (sessionStorage). Fare testleri seçimi MOUSE_DEVICE olayına yazar.
export const InputDevice = Object.freeze({ MOUSE: 'mouse', TRACKPAD: 'trackpad' });

const KEY = 'neuralid.inputDevice';

export const SAME_DEVICE_NOTE = 'Her oturumda aynı cihazı kullanın.';

export function loadInputDevice() {
  try {
    const value = window.sessionStorage.getItem(KEY);
    return Object.values(InputDevice).includes(value) ? value : null;
  } catch {
    return null;
  }
}

export function saveInputDevice(value) {
  try {
    window.sessionStorage.setItem(KEY, value);
  } catch {
    // depolama kapalıysa seçim yalnızca bu ekranda kalır
  }
}
