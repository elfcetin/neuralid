import { ACTION_LABELS } from '../flow';
import { AlertIcon, CheckIcon, CrossIcon } from '../../ui/icons';
import ResultButton from './ResultButton';

// Sonucun tonu ve açıklaması. Demo kararı: ALLOW "Kimlik doğrulandı", STEP_UP "Şüpheli", BLOCK "Reddedildi".
const TONES = Object.freeze({
  ALLOW: { tone: 'success', Icon: CheckIcon, text: 'Toplam risk şüphe eşiğinin altında kaldı.' },
  STEP_UP: { tone: 'warning', Icon: AlertIcon, text: 'Toplam risk şüphe eşiğini aştı; gerçek bir sistemde ek doğrulama istenirdi.' },
  BLOCK: { tone: 'danger', Icon: CrossIcon, text: 'Toplam risk ret eşiğini aştı; gerçek bir sistemde erişim reddedilirdi.' },
});

// Bitiş. Demo modunda oturumun sonucu (son segmentin kararı) renkli ama sakin bir kartta; veri toplama
// modunda sonuç gösterilmez, yalnızca teşekkür.
function DonePage({ verdict, reasons = [], onRestart }) {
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

export default DonePage;
