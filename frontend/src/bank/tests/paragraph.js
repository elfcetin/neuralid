// Paragraf yazma testinin saf mantığı (DOM'suz test edilir).

// Alan id'si: backend BankField.PARAGRAPH ("paragraph"); özellikleri para_ önekli
export const PARAGRAPH_FIELD = 'paragraph';

// "Devam" için yazılan metnin hedefin en az bu oranı kadar uzun olması gerekir. Hata yapmak ya da
// düzeltmemek sorun değil; amaç paragrafın sonuna kadar yazılması.
export const COMPLETE_RATIO = 0.95;

// Karakterleri kod noktası olarak böler (ğ, ş, emoji vb. tek karakter sayılır)
const chars = (text) => [...(text ?? '')];

/**
 * Hedef metnin her karakterinin durumu: yazılıp doğru (correct), yazılıp yanlış (wrong), sıradaki
 * (current) ya da henüz yazılmamış (pending). Hedeften uzun yazılan kısım extra'da sayılır.
 *
 * @returns {{ marks: {ch: string, state: string}[], typed: number, total: number, errors: number,
 *             extra: number, complete: boolean }}
 */
export function compareTyped(target, typed) {
  const want = chars(target);
  const got = chars(typed);
  let errors = 0;
  const marks = want.map((ch, i) => {
    if (i < got.length) {
      if (got[i] === ch) return { ch, state: 'correct' };
      errors += 1;
      return { ch, state: 'wrong' };
    }
    return { ch, state: i === got.length ? 'current' : 'pending' };
  });
  return {
    marks,
    typed: Math.min(got.length, want.length),
    total: want.length,
    errors,
    extra: Math.max(0, got.length - want.length),
    complete: want.length > 0 && got.length >= Math.ceil(want.length * COMPLETE_RATIO),
  };
}
