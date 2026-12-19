// Demo şifresi kuralı; backend'deki AuthService.isAcceptablePassword ile aynı (docs/API.md)
export const MIN_PASSWORD = 10;
export const MAX_PASSWORD = 64;
const MAX_PASSWORD_BYTES = 72; // BCrypt sınırı; Türkçe harfler 2 bayt

export const PASSWORD_HINT = 'Gerçek bir şifrenizi kullanmayın.';

const hasLetter = (password) => /\p{L}/u.test(password);
const hasDigit = (password) => /\p{Nd}/u.test(password);

// Kayıt formundaki anlık kural listesi: yazdıkça işaretlenir. Uzunluk sınırı (64 karakter / 72 bayt)
// listede yok, yalnızca passwordError'da.
export function passwordChecks(password) {
  return [
    { key: 'length', label: `En az ${MIN_PASSWORD} karakter`, ok: [...password].length >= MIN_PASSWORD },
    { key: 'letter', label: 'En az bir harf', ok: hasLetter(password) },
    { key: 'digit', label: 'En az bir rakam', ok: hasDigit(password) },
  ];
}

// Hata metni ya da kural sağlanıyorsa null
export function passwordError(password) {
  const length = [...password].length; // karakter (code point) sayısı
  if (length < MIN_PASSWORD) return `Şifre en az ${MIN_PASSWORD} karakter olmalı.`;
  if (length > MAX_PASSWORD || new TextEncoder().encode(password).length > MAX_PASSWORD_BYTES) {
    return 'Şifre çok uzun.';
  }
  if (!hasLetter(password) || !hasDigit(password)) return 'Şifre en az bir harf ve bir rakam içermeli.';
  return null;
}
