// Kod girişi testinin saf mantığı (DOM'suz test edilir). Kurallar backend DigitCodeFeatureExtractor.Entry ile
// aynıdır: sunucu yazımı olaylardan aynı kuralla yeniden kurar.

// Alan id'si: backend BankField.CODE ("code"); özellikleri code_ önekli
export const CODE_FIELD = 'code';
export const CODE_LENGTH = 6;
// Bir kod için en çok bu kadar gönderim; sonra sıradaki koda geçilir
export const MAX_ATTEMPTS = 3;

// Segment açılışındaki content: boşlukla ayrılmış altı haneli kodlar. Bozuksa boş liste.
export function parseCodes(content) {
  const codes = (content ?? '').trim().split(/\s+/).filter(Boolean);
  const valid = codes.length > 0 && codes.every((c) => c.length === CODE_LENGTH && /^\d+$/.test(c));
  return valid ? codes : [];
}

// Sayı tuş takımı (KeyboardEvent.code "Numpad…", NumpadEnter dahil) kapalı: yalnızca üst sıradaki rakam tuşları.
// Engellenen basış yine kaydedilir (code ile); sunucu onu yok sayar (DigitCodeFeatureExtractor.withoutNumpad).
export function isNumpadKey(code) {
  return typeof code === 'string' && code.startsWith('Numpad');
}

// Alana yalnızca rakam girer, en çok CODE_LENGTH (tarayıcıdaki maxLength gibi)
export function digitsOnly(value) {
  return (value ?? '').replace(/\D/g, '').slice(0, CODE_LENGTH);
}

export const initialState = Object.freeze({ index: 0, attempts: 0, wrong: 0, feedback: null });

/**
 * Enter: gönderim. Boş gönderim yok sayılır. Doğruysa sıradaki koda; yanlışsa deneme sayılır ve alan
 * temizlenir, MAX_ATTEMPTS yanlıştan sonra yine sıradakine geçilir.
 * @returns {{ index: number, attempts: number, wrong: number, feedback: 'correct'|'wrong'|'skipped'|null,
 *             clear: boolean }}
 */
export function submit(state, codes, typed) {
  if (!typed || state.index >= codes.length) return { ...state, clear: false };
  const correct = typed === codes[state.index];
  const attempts = state.attempts + 1;
  const wrong = state.wrong + (correct ? 0 : 1);
  if (correct) return { index: state.index + 1, attempts: 0, wrong, feedback: 'correct', clear: true };
  if (attempts >= MAX_ATTEMPTS) return { index: state.index + 1, attempts: 0, wrong, feedback: 'skipped', clear: true };
  return { index: state.index, attempts, wrong, feedback: 'wrong', clear: true };
}
