// Bitiş ekranındaki profil ilerlemesinin metni (finish / son segment cevabındaki profile). React'ten bağımsız,
// böylece DOM'suz test edilir. Sunucu yalnızca hesap sahibinin kendi oturumunda profile döner; yoksa null.

// Sayıdan sonra gelen 3. tekil iyelik eki ("5 oturumdan 3'ü", "1'i", "2'si"): son okunan kelimeye göre
const ONES = ['', 'i', 'si', 'ü', 'ü', 'i', 'sı', 'si', 'i', 'u'];
const TENS = ['', 'u', 'si', 'u', 'ı', 'si', 'ı', 'i', 'i', 'ı'];

export function trPossessive(n) {
  const abs = Math.abs(Math.trunc(n));
  let suffix;
  if (abs === 0) suffix = 'ı';
  else if (abs % 10 !== 0) suffix = ONES[abs % 10];
  else if (abs % 100 !== 0) suffix = TENS[(abs % 100) / 10];
  else if (abs % 1000 !== 0) suffix = 'ü';
  else suffix = 'i';
  return `${n}'${suffix}`;
}

/**
 * Profil ilerlemesinin cümleleri.
 *
 * @returns {{ summary: string, tests: string[] } | null} summary: genel durum; tests: geride kalan her test
 *   için bir cümle. profile yoksa null.
 */
export function progressText(profile, lang, label) {
  if (!profile || typeof profile.requiredSessions !== 'number') return null;
  const { completedSessions: done, requiredSessions: n, profileReady, completedNow } = profile;
  const en = lang === 'en';
  let summary;
  if (completedNow) {
    summary = en
      ? 'Your profile has been created. From now on, your sessions will be compared with your profile.'
      : 'Profiliniz oluştu. Bundan sonraki oturumlar profilinizle karşılaştırılacak.';
  } else if (profileReady) {
    summary = en
      ? 'Your profile is ready; this session was compared with it.'
      : 'Profiliniz hazır; bu oturum profilinizle karşılaştırıldı.';
  } else {
    const left = n - done;
    summary = en
      ? `${done} of the ${n} sessions needed for your profile ${done === 1 ? 'is' : 'are'} complete; ${left} ${left === 1 ? 'session' : 'sessions'} to go.`
      : `Profil için ${n} oturumdan ${trPossessive(done)} tamamlandı, ${left} oturum kaldı.`;
  }
  const tests = (profile.incompleteTests ?? []).map((t) => {
    const name = label(t.test);
    if (t.skippedThisSession) {
      return en
        ? `${name} was skipped in this session, so its part of the profile is incomplete (${t.completedSessions} of ${n} sessions).`
        : `${name} bu oturumda atlandığı için profilin bu bölümü eksik kaldı (${n} oturumdan ${trPossessive(t.completedSessions)} tamamlandı).`;
    }
    return en
      ? `The ${name} part of your profile is incomplete: ${t.completedSessions} of ${n} sessions.`
      : `Profilin ${name} bölümü eksik: ${n} oturumdan ${trPossessive(t.completedSessions)} tamamlandı.`;
  });
  return { summary, tests };
}
