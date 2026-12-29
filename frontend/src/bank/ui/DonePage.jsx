import { useLang, useText } from '../../i18n/language';
import { actionLabel, reasonText, segmentLabel } from '../flow';
import { AlertIcon, CheckIcon, CrossIcon } from '../../ui/icons';
import { STUDY } from '../../study';
import { progressText } from '../progress';
import ResultButton from './ResultButton';

// Sonucun tonu. Demo kararı: ALLOW "Kimlik doğrulandı", STEP_UP "Şüpheli", BLOCK "Reddedildi".
const TONES = Object.freeze({
  ALLOW: { tone: 'success', Icon: CheckIcon },
  STEP_UP: { tone: 'warning', Icon: AlertIcon },
  BLOCK: { tone: 'danger', Icon: CrossIcon },
});

const TEXT = {
  tr: {
    explain: {
      ALLOW: 'Toplam risk şüphe eşiğinin altında kaldı.',
      STEP_UP: 'Toplam risk şüphe eşiğini aştı; gerçek bir sistemde ek doğrulama istenirdi.',
      BLOCK: 'Toplam risk ret eşiğini aştı; gerçek bir sistemde erişim reddedilirdi.',
    },
    // Profil durumu: profil henüz oluşmadıysa (ilk oturumlar) test puanlanmaz
    profile: { SCORED: 'Profille karşılaştırıldı', ENROLLING: 'Profil oluşuyor' },
    demoResult: 'Demo sonucu',
    done: 'Oturum tamamlandı',
    thanks: 'Katılımınız için teşekkürler. Verileriniz kaydedildi; bu pencereyi kapatabilirsiniz.',
    completed: 'Tamamlanan testler',
    next: (code, n) => <><strong>Sonraki oturum:</strong> aynı katılımcı kodu (<strong className="mono">{code}</strong>) ve şifreyle girin. Profil için toplam en az {n} oturum gerekiyor; oturumları farklı gün ya da saatlerde yapabilirsiniz.</>,
    reasons: 'Karar nedenleri',
    restart: 'Yeni oturum başlat',
    tableCaption: 'Test sonuçları',
    head: ['Test', 'Profil', 'Davranış skoru', 'Risk', 'Karar'],
  },
  en: {
    explain: {
      ALLOW: 'The total risk stayed below the suspicion threshold.',
      STEP_UP: 'The total risk exceeded the suspicion threshold; a real system would ask for extra verification.',
      BLOCK: 'The total risk exceeded the rejection threshold; a real system would deny access.',
    },
    profile: { SCORED: 'Compared with profile', ENROLLING: 'Profile being built' },
    demoResult: 'Demo result',
    done: 'Session complete',
    thanks: 'Thank you for taking part. Your data has been saved; you can close this window.',
    completed: 'Completed tests',
    next: (code, n) => <><strong>Next session:</strong> sign in with the same participant code (<strong className="mono">{code}</strong>) and password. Your profile needs at least {n} sessions in total; you can do them on different days or at different times.</>,
    reasons: 'Reasons for the decision',
    restart: 'Start a new session',
    tableCaption: 'Test results',
    head: ['Test', 'Profile', 'Behaviour score', 'Risk', 'Decision'],
  },
};

// Bitiş. Demo modunda oturumun sonucu (son segmentin kararı) renkli ama sakin bir kartta, altında test
// test sonuç tablosu (GET …/risk segments); veri toplama modunda sonuç gösterilmez, yalnızca teşekkür,
// tamamlanan testlerin listesi ve bir sonraki oturum için hatırlatma (kod, oturum sayısı).
// Karar nedenlerinin metni sunucudan gelir (Türkçe). profile: hesabın profil ilerlemesi (finish cevabı), iki
// modda da gösterilir; sunucu yalnızca hesap sahibinin kendi oturumunda döner.
function DonePage({ verdict, reasons = [], segments = [], completed = [], actorCode, profile = null, onRestart }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const progress = progressText(profile, lang, (test) => segmentLabel(test, lang));
  const label = verdict ? actionLabel(verdict, lang) : null;
  const result = label ? TONES[verdict] : null;
  const Icon = result?.Icon ?? CheckIcon;
  return (
    <section className={`panel panel-wide result result-${result?.tone ?? 'thanks'}`} aria-labelledby="done-title">
      <div className="result-icon" aria-hidden="true"><Icon size={28} strokeWidth={2.2} /></div>
      {label && <p className="eyebrow result-eyebrow">{t.demoResult}</p>}
      <h2 id="done-title">{label ?? t.done}</h2>
      {label
        ? (
          <>
            <p className="verdict visually-hidden" data-verdict={verdict}>{t.demoResult}: {label}</p>
            <p className="result-text">{t.explain[verdict]}</p>
          </>
        )
        : <p className="result-text">{t.thanks}</p>}
      {progress && (
        <div className="callout callout-info result-progress" role="status" data-testid="profile-progress">
          <p>{progress.summary}</p>
          {progress.tests.map((line) => <p key={line}>{line}</p>)}
        </div>
      )}
      {label && segments.length > 0 && <SegmentTable segments={segments} t={t} lang={lang} />}
      {!label && completed.length > 0 && (
        <div className="result-reasons">
          <p className="result-reasons-title">{t.completed}</p>
          <ul className="result-completed">
            {completed.map((test) => <li key={test}><CheckIcon size={14} /> {segmentLabel(test, lang)}</li>)}
          </ul>
        </div>
      )}
      {!label && actorCode && (
        <div className="callout callout-info result-next" role="note">
          <p>{t.next(actorCode, STUDY.enrollSessions)}</p>
        </div>
      )}
      {label && reasons.length > 0 && (
        <div className="result-reasons">
          <p className="result-reasons-title">{t.reasons}</p>
          <ul>
            {reasons.map((r) => <li key={`${r.kind}-${r.segments?.join() ?? ''}-${r.feature ?? r.rule ?? ''}`}>{reasonText(r, lang)}</li>)}
          </ul>
        </div>
      )}
      <ResultButton onClick={onRestart}>{t.restart}</ResultButton>
    </section>
  );
}

// Her segmentin (giriş ve testler) davranış skoru, riski ve eşiklerin verdiği karar
function SegmentTable({ segments, t, lang }) {
  const number = (v) => v.toLocaleString(lang === 'en' ? 'en-GB' : 'tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return (
    <div className="result-segments-wrap">
      <table className="result-segments">
        <caption>{t.tableCaption}</caption>
        <thead>
          <tr>{t.head.map((h) => <th key={h} scope="col">{h}</th>)}</tr>
        </thead>
        <tbody>
          {segments.map((s) => (
            <tr key={s.segment}>
              <th scope="row">{segmentLabel(s.segment, lang)}</th>
              <td>{t.profile[s.profileStatus] ?? s.profileStatus ?? '—'}</td>
              <td>{typeof s.behaviorScore === 'number' ? number(s.behaviorScore) : '—'}</td>
              <td>{s.segmentRisk ?? '—'}</td>
              <td data-action={s.action}>{actionLabel(s.action, lang) ?? '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export default DonePage;
