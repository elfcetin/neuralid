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

// Ekranda yazan kelime içeriğin dilinde (hesaba bağlı, segment.language; V14). Olay değerlerinde harf kodu
// (R G B Y) gider: sunucu dilden bağımsız çıkarır, iki dil yalnızca ayrı görev satırıdır (profiller karışmasın).
const WORDS = Object.freeze({
  tr: Object.freeze({ R: 'KIRMIZI', G: 'YEŞİL', B: 'MAVİ', Y: 'SARI' }),
  en: Object.freeze({ R: 'RED', G: 'GREEN', B: 'BLUE', Y: 'YELLOW' }),
});

// Tuş açıklamasındaki renk adı arayüz dilinde
const NAMES = Object.freeze({
  tr: Object.freeze({ R: 'kırmızı', G: 'yeşil', B: 'mavi', Y: 'sarı' }),
  en: Object.freeze({ R: 'red', G: 'green', B: 'blue', Y: 'yellow' }),
});

export function stroopWord(color, contentLanguage) {
  return (WORDS[contentLanguage] ?? WORDS.tr)[color];
}

export function colorName(color, uiLanguage) {
  return (NAMES[uiLanguage] ?? NAMES.tr)[color];
}

// Tuş (KeyboardEvent.code; klavye düzeninden bağımsız) → renk
export const KEY_COLORS = Object.freeze(Object.fromEntries(COLOR_ORDER.map((c) => [COLORS[c].key, c])));

export const FIXATION_MS = 400;   // "+" işareti
export const TIMEOUT_MS = 2500;   // cevap için süre
export const FEEDBACK_MS = 600;   // yalnızca alıştırmada

// Dizi herkes için aynı. Bir kez sabit tohumla (20261220) üretildi: 24 asıl deneme (dizi 2, V13; dizi 1'de 40),
// her renk 6 kez, yarısı uyumlu; her kelime de 6 kez; aynı renk ya da aynı kelime art arda gelmez; dört uyumlu
// ya da dört uyumsuz art arda gelmez.
// Biçim: kelime, renk, deneme sonrası bekleme (×100 ms).
function decode(text) {
  return Object.freeze(text.split(' ').map((t) => Object.freeze({
    word: t[0], ink: t[1], iti: Number(t[2]) * 100, congruent: t[0] === t[1],
  })));
}

export const PRACTICE = decode('RB3 YY3 GR5 RY6 GG3 RR4 BB3 RG4');
export const TRIALS = decode('YY3 GG4 RY4 YG7 RR6 BB6 RR4 BY6 GG7 YB6 GY6 RG6 '
  + 'BB3 YR4 BG4 GB4 RR5 YY7 GR5 RB3 BR6 GG6 YY5 BB6');

export const Phase = Object.freeze({ PRACTICE: 'P', TEST: 'T' });

export function stimulusValue(phase, index, trial) {
  return `${phase}:${index}:${trial.word}:${trial.ink}`;
}

export function responseValue(phase, index, trial, answer) {
  return `${phase}:${index}:${answer}:${answer === trial.ink ? 1 : 0}`;
}
