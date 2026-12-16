// Demo şifresi kuralı; backend'deki AuthService.isAcceptablePassword ile aynı (docs/API.md)
export const MIN_PASSWORD = 10;
export const MAX_PASSWORD = 64;
const MAX_PASSWORD_BYTES = 72; // BCrypt sınırı; Türkçe harfler 2 bayt

export const PASSWORD_HINT = 'En az 10 karakter, harf ve rakam içersin. Gerçek bir şifrenizi kullanmayın.';

// Hata metni ya da kural sağlanıyorsa null
export function passwordError(password) {
  const length = [...password].length; // karakter (code point) sayısı
  if (length < MIN_PASSWORD) return `Şifre en az ${MIN_PASSWORD} karakter olmalı.`;
  if (length > MAX_PASSWORD || new TextEncoder().encode(password).length > MAX_PASSWORD_BYTES) {
    return 'Şifre çok uzun.';
  }
  if (!/\p{L}/u.test(password) || !/\p{Nd}/u.test(password)) return 'Şifre en az bir harf ve bir rakam içermeli.';
  return null;
}
