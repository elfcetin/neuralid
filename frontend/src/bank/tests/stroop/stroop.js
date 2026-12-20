// Stroop testinin sabitleri ve saf mantığı (DOM'suz test edilir). Backend StroopFeatureExtractor olayların
// değerinden okur; dizi yalnızca burada.

export const StroopEventType = Object.freeze({
  STIMULUS: 'STROOP_STIMULUS', // "aşama:deneme:kelime:renk"
  RESPONSE: 'STROOP_RESPONSE', // "aşama:deneme:cevap:doğru" (1/0)
  TIMEOUT: 'STROOP_TIMEOUT',   // "aşama:deneme"
  KEYDOWN: 'KEYSTROKE',        // KeyboardEvent.code (ör. "KeyD")
  KEYUP: 'KEY_UP',
});

// Renkler: R kırmızı, G yeşil, B mavi, Y sarı. Mürekkep renkleri koyu, sabit bir zeminde (temadan bağımsız)
export const COLORS = Object.freeze({
  R: Object.freeze({ word: 'KIRMIZI', name: 'kırmızı', ink: '#ef4444', key: 'KeyD', label: 'D' }),
  G: Object.freeze({ word: 'YEŞİL', name: 'yeşil', ink: '#22c55e', key: 'KeyF', label: 'F' }),
  B: Object.freeze({ word: 'MAVİ', name: 'mavi', ink: '#60a5fa', key: 'KeyJ', label: 'J' }),
  Y: Object.freeze({ word: 'SARI', name: 'sarı', ink: '#facc15', key: 'KeyK', label: 'K' }),
});
export const COLOR_ORDER = Object.freeze(['R', 'G', 'B', 'Y']);

// Tuş (KeyboardEvent.code; klavye düzeninden bağımsız) → renk
export const KEY_COLORS = Object.freeze(Object.fromEntries(COLOR_ORDER.map((c) => [COLORS[c].key, c])));

export const FIXATION_MS = 400;   // "+" işareti
export const TIMEOUT_MS = 2500;   // cevap için süre
export const FEEDBACK_MS = 600;   // yalnızca alıştırmada

// Dizi herkes için aynı. Bir kez sabit tohumla (20261220) üretildi: asıl denemelerde her renk 10 kez, yarısı
// uyumlu; aynı renk ya da aynı kelime art arda gelmez; dört uyumlu ya da dört uyumsuz art arda gelmez.
// Biçim: kelime, renk, deneme sonrası bekleme (×100 ms).
function decode(text) {
  return Object.freeze(text.split(' ').map((t) => Object.freeze({
    word: t[0], ink: t[1], iti: Number(t[2]) * 100, congruent: t[0] === t[1],
  })));
}

export const PRACTICE = decode('RB3 YY3 GR5 RY6 GG3 RR4 BB3 RG4');
export const TRIALS = decode('GG3 YB7 RG4 GY5 RR3 BB6 RR3 BG4 YY4 GG4 BB6 YG3 RY4 BR6 YY4 GB3 RR7 GG7 BB7 RY4 '
  + 'GG6 YR7 RB5 GR7 YY5 RR6 BY4 RB6 YY3 GR3 BB6 GG5 YY3 BR4 GY7 RG7 BB3 RR5 BG3 GB3');

export const Phase = Object.freeze({ PRACTICE: 'P', TEST: 'T' });

export function stimulusValue(phase, index, trial) {
  return `${phase}:${index}:${trial.word}:${trial.ink}`;
}

export function responseValue(phase, index, trial, answer) {
  return `${phase}:${index}:${answer}:${answer === trial.ink ? 1 : 0}`;
}
