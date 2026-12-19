import { ACTION_LABELS } from '../flow';
import ResultButton from './ResultButton';

// Bitiş. Demo modunda oturumun sonucu (son segmentin kararı): ALLOW "Kimlik doğrulandı",
// STEP_UP "Şüpheli", BLOCK "Reddedildi". Veri toplama modunda sonuç gösterilmez.
function DonePage({ verdict, reasons = [], onRestart }) {
  const label = verdict ? ACTION_LABELS[verdict] : null;
  return (
    <section className={`bank-panel result result-${verdict === 'ALLOW' || !verdict ? 'done' : 'blocked'}`}
      aria-labelledby="done-title">
      <div className="result-icon" aria-hidden="true">{verdict && verdict !== 'ALLOW' ? '!' : '✓'}</div>
      <h2 id="done-title">{label ?? 'Oturum tamamlandı'}</h2>
      {label
        ? <p className="verdict" data-verdict={verdict}>Demo sonucu: {label}</p>
        : <p>Katılımınız için teşekkürler.</p>}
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
