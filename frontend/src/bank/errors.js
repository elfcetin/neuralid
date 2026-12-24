// API hatalarının (docs/API.md'deki code alanı) kullanıcıya gösterilen metni
import { ApiError } from '../services/apiClient.js';

const MESSAGES = Object.freeze({
  INVALID_CREDENTIALS: 'Kullanıcı adı veya şifre hatalı.',
  USERNAME_TAKEN: 'Bu kodla zaten bir hesap var. Daha önce katıldıysanız giriş yapın; ilk kez katılıyorsanız '
    + 'başa dönüp yeni bir kod alın.',
  ACTOR_MISMATCH: 'Hesabı yalnızca kendi katılımcı kodunuzla oluşturabilirsiniz.',
  CONSENT_REQUIRED: 'Devam etmek için katılım onayı gerekli.',
  VALIDATION: 'Girilen bilgiler geçersiz. Kontrol edip tekrar deneyin.',
  TOO_MANY_ATTEMPTS: 'Çok fazla hatalı deneme yapıldı.',
  CHALLENGE_EXPIRED: 'Kodun süresi doldu. Yeni kod isteyin.',
  BANK_SESSION_CLOSED: 'Oturumunuz kapandı. Yeniden giriş yapın.',
  BANK_SESSION_NOT_FOUND: 'Oturumunuz bulunamadı. Yeniden giriş yapın.',
  SEGMENT_OUT_OF_ORDER: 'Testler sırayla yapılmalı. Yeniden giriş yapın.',
  STEP_UP_DISABLED: 'SMS doğrulaması şu anda kapalı.',
  SESSION_NOT_FINISHED: 'Oturumda bitirilmemiş test var. Yeniden giriş yapın.',
});

const MESSAGES_EN = Object.freeze({
  INVALID_CREDENTIALS: 'Wrong username or password.',
  USERNAME_TAKEN: 'An account with this code already exists. If you took part before, sign in; if this is your '
    + 'first time, go back to the start and get a new code.',
  ACTOR_MISMATCH: 'You can only create an account with your own participant code.',
  CONSENT_REQUIRED: 'Consent is required to continue.',
  VALIDATION: 'The information entered is not valid. Check it and try again.',
  TOO_MANY_ATTEMPTS: 'Too many failed attempts.',
  CHALLENGE_EXPIRED: 'The code has expired. Request a new one.',
  BANK_SESSION_CLOSED: 'Your session has closed. Please sign in again.',
  BANK_SESSION_NOT_FOUND: 'Your session was not found. Please sign in again.',
  SEGMENT_OUT_OF_ORDER: 'The tests must be done in order. Please sign in again.',
  STEP_UP_DISABLED: 'SMS verification is currently off.',
  SESSION_NOT_FINISHED: 'A test in this session is unfinished. Please sign in again.',
});

const OTHER = Object.freeze({
  tr: {
    wrongCode: (left) => (typeof left === 'number' ? `Kod hatalı. ${left} deneme hakkınız kaldı.` : 'Kod hatalı.'),
    unexpected: 'Beklenmeyen bir hata oluştu. Tekrar deneyin.',
    network: 'Sunucuya ulaşılamadı. Bağlantınızı kontrol edip tekrar deneyin.',
  },
  en: {
    wrongCode: (left) => (typeof left === 'number'
      ? `Wrong code. ${left} ${left === 1 ? 'attempt' : 'attempts'} left.` : 'Wrong code.'),
    unexpected: 'Something went wrong. Please try again.',
    network: 'Could not reach the server. Check your connection and try again.',
  },
});

export function errorMessage(err, lang = 'tr') {
  const other = OTHER[lang] ?? OTHER.tr;
  if (err instanceof ApiError) {
    if (err.code === 'WRONG_CODE') return other.wrongCode(err.details?.attemptsLeft);
    return (lang === 'en' ? MESSAGES_EN : MESSAGES)[err.code] ?? other.unexpected;
  }
  // fetch ağ hatası ya da zaman aşımı
  return other.network;
}
