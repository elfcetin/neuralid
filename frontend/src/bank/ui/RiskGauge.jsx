import { useState } from 'react';
import { ACTION_LABELS, riskLevel, segmentLabel } from '../flow';

// Yalnızca demo modunda: GET /bank-sessions/{id}/risk cevabı. Üstte son risk skoru (0–1000) ve
// uygulanan karar, açılınca karar paneli. Ölçüm yokken karar da gösterilmez: "Kimlik doğrulandı"
// yanıltıcı olurdu.
function RiskGauge({ risk }) {
  const [open, setOpen] = useState(false);
  const score = typeof risk?.score === 'number' ? risk.score : null;
  const level = riskLevel(risk) ?? 'none';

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
        <span className="risk-dot" aria-hidden="true" />
        {ACTION_LABELS[risk?.action] ?? 'Henüz ölçüm yok'}
        {risk?.stepUpPassed && <span className="risk-verified"> · SMS doğrulandı</span>}
      </p>
      {score !== null && (
        <>
          <button type="button" className="btn-link risk-toggle" aria-expanded={open} onClick={() => setOpen(!open)}>
            {open ? 'Karar panelini gizle' : 'Karar paneli'}
          </button>
          {open && <DecisionPanel risk={risk} />}
        </>
      )}
    </section>
  );
}

// Segment segment risk ve eşiklerin verdiği karar, ardından nedenler
function DecisionPanel({ risk }) {
  return (
    <div className="risk-panel">
      <table className="risk-segments">
        <thead>
          <tr><th scope="col">Segment</th><th scope="col">Davranış</th><th scope="col">Kural</th><th scope="col">Toplam</th><th scope="col">Karar</th></tr>
        </thead>
        <tbody>
          {risk.segments.map((s) => (
            <tr key={s.segment}>
              <th scope="row">{segmentLabel(s.segment)}</th>
              <td>{s.segmentRisk ?? (s.profileStatus === 'ENROLLING' ? 'profil yok' : '—')}</td>
              <td>{s.rulePoints > 0 ? `+${s.rulePoints}` : '0'}</td>
              <td><strong>{s.riskScore}</strong></td>
              <td>{ACTION_LABELS[s.action]}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="risk-panel-title">Nedenler</p>
      {risk.reasons.length > 0
        ? <ul>{risk.reasons.map((r) => <li key={`${r.kind}-${r.segments?.join() ?? ''}-${r.feature ?? r.rule ?? ''}`}>{r.text}</li>)}</ul>
        : <p className="risk-panel-note">Belirgin bir sapma ya da kural yok.</p>}
      <p className="risk-panel-note">
        Eşikler: {risk.stepUpAt} ve üstü şüpheli, {risk.blockAt} ve üstü reddedildi.
      </p>
    </div>
  );
}

export default RiskGauge;
