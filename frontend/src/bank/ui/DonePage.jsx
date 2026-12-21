import { ACTION_LABELS, segmentLabel } from '../flow';
import { AlertIcon, CheckIcon, CrossIcon } from '../../ui/icons';
import { STUDY } from '../../study';
import ResultButton from './ResultButton';

// Sonucun tonu ve açıklaması. Demo kararı: ALLOW "Kimlik doğrulandı", STEP_UP "Şüpheli", BLOCK "Reddedildi".
const TONES = Object.freeze({
  ALLOW: { tone: 'success', Icon: CheckIcon, text: 'Toplam risk şüphe eşiğinin altında kaldı.' },
  STEP_UP: { tone: 'warning', Icon: AlertIcon, text: 'Toplam risk şüphe eşiğini aştı; gerçek bir sistemde ek doğrulama istenirdi.' },
  BLOCK: { tone: 'danger', Icon: CrossIcon, text: 'Toplam risk ret eşiğini aştı; gerçek bir sistemde erişim reddedilirdi.' },
});

// Profil durumu: profil henüz oluşmadıysa (ilk oturumlar) test puanlanmaz
const PROFILE_LABELS = Object.freeze({ SCORED: 'Profille karşılaştırıldı', ENROLLING: 'Profil oluşuyor' });

// Bitiş. Demo modunda oturumun sonucu (son segmentin kararı) renkli ama sakin bir kartta, altında test
// test sonuç tablosu (GET …/risk segments); veri toplama modunda sonuç gösterilmez, yalnızca teşekkür ve
// tamamlanan testlerin listesi ve bir sonraki oturum için hatırlatma (kod, oturum sayısı).
function DonePage({ verdict, reasons = [], segments = [], completed = [], actorCode, onRestart }) {
  const label = verdict ? ACTION_LABELS[verdict] : null;
  const result = label ? TONES[verdict] : null;
  const Icon = result?.Icon ?? CheckIcon;
  return (
    <section className={`panel panel-wide result result-${result?.tone ?? 'thanks'}`} aria-labelledby="done-title">
      <div className="result-icon" aria-hidden="true"><Icon size={28} strokeWidth={2.2} /></div>
      {label && <p className="eyebrow result-eyebrow">Demo sonucu</p>}
      <h2 id="done-title">{label ?? 'Oturum tamamlandı'}</h2>
      {label
        ? (
          <>
            <p className="verdict visually-hidden" data-verdict={verdict}>Demo sonucu: {label}</p>
            <p className="result-text">{result.text}</p>
          </>
        )
        : <p className="result-text">Katılımınız için teşekkürler. Verileriniz kaydedildi; bu pencereyi kapatabilirsiniz.</p>}
      {label && segments.length > 0 && <SegmentTable segments={segments} />}
      {!label && completed.length > 0 && (
        <div className="result-reasons">
          <p className="result-reasons-title">Tamamlanan testler</p>
          <ul className="result-completed">
            {completed.map((t) => <li key={t}><CheckIcon size={14} /> {segmentLabel(t)}</li>)}
          </ul>
        </div>
      )}
      {!label && actorCode && (
        <div className="callout callout-info result-next" role="note">
          <p>
            <strong>Sonraki oturum:</strong> aynı katılımcı kodu (<strong className="mono">{actorCode}</strong>) ve
            şifreyle girin. Profil için toplam en az {STUDY.enrollSessions} oturum gerekiyor; oturumları farklı
            gün ya da saatlerde yapabilirsiniz.
          </p>
        </div>
      )}
      {label && reasons.length > 0 && (
        <div className="result-reasons">
          <p className="result-reasons-title">Karar nedenleri</p>
          <ul>
            {reasons.map((r) => <li key={`${r.kind}-${r.segments?.join() ?? ''}-${r.feature ?? r.rule ?? ''}`}>{r.text}</li>)}
          </ul>
        </div>
      )}
      <ResultButton onClick={onRestart}>Yeni oturum başlat</ResultButton>
    </section>
  );
}

// Her segmentin (giriş ve testler) davranış skoru, riski ve eşiklerin verdiği karar
function SegmentTable({ segments }) {
  return (
    <div className="result-segments-wrap">
      <table className="result-segments">
        <caption>Test sonuçları</caption>
        <thead>
          <tr>
            <th scope="col">Test</th>
            <th scope="col">Profil</th>
            <th scope="col">Davranış skoru</th>
            <th scope="col">Risk</th>
            <th scope="col">Karar</th>
          </tr>
        </thead>
        <tbody>
          {segments.map((s) => (
            <tr key={s.segment}>
              <th scope="row">{segmentLabel(s.segment)}</th>
              <td>{PROFILE_LABELS[s.profileStatus] ?? s.profileStatus ?? '—'}</td>
              <td>{typeof s.behaviorScore === 'number' ? s.behaviorScore.toFixed(2).replace('.', ',') : '—'}</td>
              <td>{s.segmentRisk ?? '—'}</td>
              <td data-action={s.action}>{ACTION_LABELS[s.action] ?? '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export default DonePage;
