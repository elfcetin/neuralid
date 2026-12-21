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

export function errorMessage(err) {
  if (err instanceof ApiError) {
    if (err.code === 'WRONG_CODE') {
      const left = err.details?.attemptsLeft;
      return typeof left === 'number' ? `Kod hatalı. ${left} deneme hakkınız kaldı.` : 'Kod hatalı.';
    }
    return MESSAGES[err.code] ?? 'Beklenmeyen bir hata oluştu. Tekrar deneyin.';
  }
  // fetch ağ hatası ya da zaman aşımı
  return 'Sunucuya ulaşılamadı. Bağlantınızı kontrol edip tekrar deneyin.';
}
