import { v5 as uuidv5 } from 'uuid';

// NeuralID katılımcı kodları için sabit UUID v5 namespace'i.
// ⚠️ ASLA DEĞİŞTİRMEYİN: userID = v5(kod, bu namespace). Değişirse aynı kod farklı bir
// userID üretir ve önceki oturumlar o katılımcıyla eşleşmez (kişi bazlı analiz bozulur).
// Bir kez rastgele üretildi (uuidgen); bir anlamı yok, sadece sabit olması önemli.
export const NEURALID_NAMESPACE = '51662971-fb17-4646-8158-03126c16a352';

export const PARTICIPANT_CODE_PATTERN = /^[A-Z0-9-]{2,20}$/;

// Baştaki/sondaki boşlukları kırpar, büyük harfe çevirir ("p07 " -> "P07").
// toUpperCase (locale'siz): Türkçe locale'de "i" -> "İ" olurdu ve kural dışı kalırdı.
export function normalizeParticipantCode(raw) {
  return String(raw ?? '').trim().toUpperCase();
}

// 2–20 karakter; yalnızca A–Z, 0–9 ve tire (normalize edildikten sonra)
export function isValidParticipantCode(raw) {
  return PARTICIPANT_CODE_PATTERN.test(normalizeParticipantCode(raw));
}

// Aynı kod -> her cihazda/tarayıcıda aynı userID
export function participantUserId(raw) {
  const code = normalizeParticipantCode(raw);
  if (!PARTICIPANT_CODE_PATTERN.test(code)) {
    throw new Error(`Geçersiz katılımcı kodu: "${code}"`);
  }
  return uuidv5(code, NEURALID_NAMESPACE);
}

// Yeni katılımcıya kod: "NID-" + 5 karakter, karışabilen harf/rakamlar (0/O, 1/I/L) yok. 31^5 ≈ 28 milyon
// olasılık; çakışma pratikte yok, olsa da kayıtta USERNAME_TAKEN ile yakalanır (sunucu aynı kodla ikinci hesabı
// açmaz). Kurala (PARTICIPANT_CODE_PATTERN) uyar.
export const CODE_ALPHABET = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';

export function generateParticipantCode(random = cryptoRandom) {
  let body = '';
  for (const n of random(5)) body += CODE_ALPHABET[n % CODE_ALPHABET.length];
  return `NID-${body}`;
}

function cryptoRandom(count) {
  return Array.from(globalThis.crypto.getRandomValues(new Uint32Array(count)));
}

// Katılımcının kendi kodu yalnızca kendi tarayıcısında hatırlanır (sonraki oturumda hazır gelsin).
// Depolama kapalıysa (gizli sekme, ayar) sessizce vazgeçilir.
const SAVED_CODE_KEY = 'neuralid-participant-code';

export function loadSavedCode() {
  try {
    const code = globalThis.localStorage?.getItem(SAVED_CODE_KEY) ?? '';
    return isValidParticipantCode(code) ? normalizeParticipantCode(code) : '';
  } catch {
    return '';
  }
}

export function saveCode(code) {
  try {
    globalThis.localStorage?.setItem(SAVED_CODE_KEY, normalizeParticipantCode(code));
  } catch {
    // depolama yoksa yalnızca hatırlanmaz
  }
}
