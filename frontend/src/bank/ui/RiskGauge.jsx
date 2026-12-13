import { useState } from 'react';
import { ACTION_LABELS, riskLevel } from '../flow';

// Yalnızca demo modunda: son segment sonundaki risk skoru (0–1000), karar ve nedenler. Sunucu risk
// döndürmediyse (null) karar da gösterilmez: ölçüm yokken "Geçir" yanıltıcı olurdu.
function RiskGauge({ risk, action }) {
  const [open, setOpen] = useState(false);
  const score = typeof risk?.score === 'number' ? risk.score : null;
  const level = riskLevel(score) ?? 'none';
  const reasons = risk?.reasons ?? [];

  return (
    <section className={`risk-gauge risk-${level}`} aria-label="Risk göstergesi">
      <div className="risk-gauge-head" aria-live="polite">
        <span className="risk-gauge-label">Risk</span>
        <strong className="risk-gauge-score">{score ?? '—'}</strong>
        <span className="risk-gauge-max">/ 1000</span>
      </div>
      <div className="risk-bar" aria-hidden="true">
        <div className="risk-bar-fill" style={{ width: `${score === null ? 0 : score / 10}%` }} />
      </div>
      <p className="risk-action">
        {score === null ? 'Henüz ölçüm yok' : ACTION_LABELS[action]}
      </p>
      {reasons.length > 0 && (
        <>
          <button type="button" className="btn-link risk-toggle" aria-expanded={open} onClick={() => setOpen(!open)}>
            {open ? 'Nedenleri gizle' : 'Nedenler'}
          </button>
          {open && (
            <ul className="risk-reasons">
              {reasons.map((r) => <li key={`${r.segment}-${r.feature ?? r.rule}`}>{r.text}</li>)}
            </ul>
          )}
        </>
      )}
    </section>
  );
}

export default RiskGauge;
