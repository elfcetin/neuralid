// Demo şifresi kuralı; backend'deki AuthService.isAcceptablePassword ile aynı (docs/API.md)
export const MIN_PASSWORD = 10;
export const MAX_PASSWORD = 64;
const MAX_PASSWORD_BYTES = 72; // BCrypt sınırı; Türkçe harfler 2 bayt

export const PASSWORD_HINT = 'Gerçek bir şifrenizi kullanmayın.';

const TEXT = Object.freeze({
  tr: {
    hint: PASSWORD_HINT,
    length: `En az ${MIN_PASSWORD} karakter`,
    letter: 'En az bir harf',
    digit: 'En az bir rakam',
    tooShort: `Şifre en az ${MIN_PASSWORD} karakter olmalı.`,
    tooLong: 'Şifre çok uzun.',
    needsBoth: 'Şifre en az bir harf ve bir rakam içermeli.',
  },
  en: {
    hint: 'Do not use one of your real passwords.',
    length: `At least ${MIN_PASSWORD} characters`,
    letter: 'At least one letter',
    digit: 'At least one digit',
    tooShort: `The password must be at least ${MIN_PASSWORD} characters.`,
    tooLong: 'The password is too long.',
    needsBoth: 'The password must contain a letter and a digit.',
  },
});

const text = (lang) => TEXT[lang] ?? TEXT.tr;

export function passwordHint(lang = 'tr') {
  return text(lang).hint;
}

const hasLetter = (password) => /\p{L}/u.test(password);
const hasDigit = (password) => /\p{Nd}/u.test(password);

// Kayıt formundaki anlık kural listesi: yazdıkça işaretlenir. Uzunluk sınırı (64 karakter / 72 bayt)
// listede yok, yalnızca passwordError'da.
export function passwordChecks(password, lang = 'tr') {
  const t = text(lang);
  return [
    { key: 'length', label: t.length, ok: [...password].length >= MIN_PASSWORD },
    { key: 'letter', label: t.letter, ok: hasLetter(password) },
    { key: 'digit', label: t.digit, ok: hasDigit(password) },
  ];
}

// Hata metni ya da kural sağlanıyorsa null
export function passwordError(password, lang = 'tr') {
  const t = text(lang);
  const length = [...password].length; // karakter (code point) sayısı
  if (length < MIN_PASSWORD) return t.tooShort;
  if (length > MAX_PASSWORD || new TextEncoder().encode(password).length > MAX_PASSWORD_BYTES) {
    return t.tooLong;
  }
  if (!hasLetter(password) || !hasDigit(password)) return t.needsBoth;
  return null;
}
