// Demo sonuç ekranının saf (React'siz, ağsız) mantığı: durum metni, skor metni, genel karar.
// Bir görevin doğrulama kaydı (entry):
//   { state: 'pending' }                 -> henüz cevap yok, sorgulanıyor
//   { state: 'failed' }                  -> 10 denemede sonuç gelmedi
//   { state: 'done', result: {...} }     -> backend cevabı (status, enrolledCount, requiredSessions, score, threshold)

export const VerificationStatus = Object.freeze({
  ENROLLING: 'ENROLLING',
  ACCEPTED: 'ACCEPTED',
  REJECTED: 'REJECTED',
});

// Ekranda gösterilecek durum metni
export function statusLabel(entry) {
  if (!entry || entry.state === 'pending') return 'Bekleniyor…';
  if (entry.state === 'failed') return 'İşlenemedi';
  const { status, enrolledCount, requiredSessions } = entry.result;
  switch (status) {
    case VerificationStatus.ENROLLING:
      return `Kayıt (${enrolledCount}/${requiredSessions})`;
    case VerificationStatus.ACCEPTED:
      return 'Doğrulandı';
    case VerificationStatus.REJECTED:
      return 'Şüpheli';
    default:
      return 'İşlenemedi';
  }
}

// Renk için: 'accepted' (yeşil), 'rejected' (kırmızı), 'neutral' (gri)
export function statusTone(entry) {
  if (entry?.state !== 'done') return 'neutral';
  if (entry.result.status === VerificationStatus.ACCEPTED) return 'accepted';
  if (entry.result.status === VerificationStatus.REJECTED) return 'rejected';
  return 'neutral';
}

// 2 ondalık, Türkçe ondalık ayırıcı: 1.4237 -> "1,42"
export function formatScore(value) {
  return value.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

// "1,42 / eşik 3,00"; skor yoksa (ENROLLING, bekleniyor, işlenemedi) "—"
export function scoreLabel(entry) {
  if (entry?.state !== 'done') return '—';
  const { status, score, threshold } = entry.result;
  if (status === VerificationStatus.ENROLLING || score == null) return '—';
  return threshold == null
    ? formatScore(score)
    : `${formatScore(score)} / eşik ${formatScore(threshold)}`;
}

// Tablonun altındaki genel karar.
// X = Doğrulandı, Y = karar verilen (Doğrulandı + Şüpheli) görev sayısı; kayıt aşamasındaki
// görevler paydaya girmez, çünkü onlar için henüz bir karar yok.
export function overallVerdict(entries) {
  const list = entries ?? [];
  const results = list.filter((e) => e?.state === 'done').map((e) => e.result.status);
  const accepted = results.filter((s) => s === VerificationStatus.ACCEPTED).length;
  const rejected = results.filter((s) => s === VerificationStatus.REJECTED).length;
  const enrolling = results.filter((s) => s === VerificationStatus.ENROLLING).length;
  const pending = list.filter((e) => !e || e.state === 'pending').length;

  if (accepted + rejected > 0) return `${accepted}/${accepted + rejected} görev doğrulandı`;
  if (pending > 0) return 'Sonuçlar bekleniyor…';
  if (enrolling > 0) return 'Profil oluşturuluyor: bir tur daha gerekli';
  return 'Sonuçlar işlenemedi';
}
