// Bitiş ekranındaki "Profiliniz" kartının içeriği (finish / son segment cevabındaki profile). React'ten
// bağımsız, böylece DOM'suz test edilir. Sunucu yalnızca hesap sahibinin kendi oturumunda profile döner;
// yoksa kart çıkmaz.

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

const TEXT = {
  tr: {
    title: 'Profiliniz',
    created: 'Profiliniz oluştu',
    ready: 'Profiliniz hazır',
    count: (done, n) => `${done} / ${n} oturum`,
    remaining: (left) => `${left} oturum daha yapınca profiliniz oluşacak.`,
    createdHint: 'Bundan sonraki oturumlar profilinizle karşılaştırılacak.',
    readyHint: 'Bu oturum profilinizle karşılaştırıldı.',
    progress: (done, n) => `${n} oturumdan ${trPossessive(done)} tamamlandı`,
    stroopWillBe: 'Stroop\'u atladığınız için profiliniz Stroop olmadan kurulacak.',
    stroopWas: 'Stroop\'u atladığınız için profiliniz Stroop olmadan kuruldu.',
  },
  en: {
    title: 'Your profile',
    created: 'Your profile has been created',
    ready: 'Your profile is ready',
    count: (done, n) => `${done} / ${n} ${n === 1 ? 'session' : 'sessions'}`,
    remaining: (left) => `Your profile will be created after ${left} more ${left === 1 ? 'session' : 'sessions'}.`,
    createdHint: 'From now on, your sessions will be compared with your profile.',
    readyHint: 'This session was compared with your profile.',
    progress: (done, n) => `${done} of ${n} sessions completed`,
    stroopWillBe: 'Because you skipped Stroop, your profile will be built without it.',
    stroopWas: 'Because you skipped Stroop, your profile was built without it.',
  },
};

/**
 * Kartın metinleri ve gösterge değerleri.
 *
 * @returns {{ ready: boolean, title: string, count: string, done: number, total: number, hint: string,
 *   progressLabel: string, note: string | null } | null} note: Stroop bu oturumda atlandıysa küçük not.
 *   profile yoksa null.
 */
export function profileCard(profile, lang) {
  if (!profile || typeof profile.requiredSessions !== 'number') return null;
  const t = TEXT[lang === 'en' ? 'en' : 'tr'];
  const total = profile.requiredSessions;
  const ready = Boolean(profile.profileReady);
  const done = ready ? total : Math.min(Math.max(profile.completedSessions ?? 0, 0), total);
  let title = t.title;
  let hint = t.remaining(total - done);
  if (profile.completedNow) {
    title = t.created;
    hint = t.createdHint;
  } else if (ready) {
    title = t.ready;
    hint = t.readyHint;
  }
  const stroopSkipped = (profile.incompleteTests ?? []).some((x) => x.test === 'STROOP' && x.skippedThisSession);
  return {
    ready, title, count: t.count(done, total), done, total, hint,
    progressLabel: t.progress(done, total),
    note: stroopSkipped ? (ready ? t.stroopWas : t.stroopWillBe) : null,
  };
}
