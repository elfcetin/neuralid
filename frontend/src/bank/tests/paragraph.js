// Paragraf yazma testinin saf mantığı (DOM'suz test edilir).

// Alan id'si: backend BankField.PARAGRAPH ("paragraph"); özellikleri para_ önekli
export const PARAGRAPH_FIELD = 'paragraph';

// "Tekrar yaz" işareti: FOCUS olayının değeri. Backend (ParagraphFeatureExtractor.RESET_MARKER) hata oranını
// yazılan metni baştan izleyerek hesaplar; süre özellikleri iki denemeyi de kapsar.
export const RESET_MARKER = 'paragraph-reset';

// Paragraf talimatındaki not (onay ekranında "Bu çalışma …" diye yazar); tuş konumları ve kategoriler Türkçe Q'ya göre
export const TURKISH_Q_NOTE = 'Bu test Türkçe Q klavye gerektirir.';

// Paragraf sonunda doğruluk bunun altındaysa nazik bir uyarı ve bir kez "Baştan yaz" hakkı
export const LOW_ACCURACY = 0.8;

// Karakterleri kod noktası olarak böler (ğ, ş, emoji vb. tek karakter sayılır)
const chars = (text) => [...(text ?? '')];

/**
 * Hedef metnin her karakterinin durumu: yazılıp doğru (correct), yazılıp yanlış (wrong), sıradaki
 * (current) ya da henüz yazılmamış (pending). Hedeften uzun yazılan kısım extra'da sayılır.
 * complete: metnin sonuna gelindi (yazılan, hedef kadar uzun; hatalar engellemez).
 * accuracy: hedefin doğru yazılan karakterlerinin oranı (0–1).
 *
 * @returns {{ marks: {ch: string, state: string}[], typed: number, total: number, errors: number,
 *             extra: number, complete: boolean, accuracy: number }}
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
  const typedCount = Math.min(got.length, want.length);
  return {
    marks,
    typed: typedCount,
    total: want.length,
    errors,
    extra: Math.max(0, got.length - want.length),
    complete: want.length > 0 && got.length >= want.length,
    accuracy: want.length === 0 ? 0 : (typedCount - errors) / want.length,
  };
}

// Metnin sonunda, doğruluk düşükse ve tekrar hakkı kullanılmadıysa "Baştan yaz" önerilir
export function offersRetry(result, retried) {
  return result.complete && result.accuracy < LOW_ACCURACY && !retried;
}
