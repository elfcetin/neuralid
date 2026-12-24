import { useState } from 'react';
import { useLang, useText } from '../../i18n/language';
import { actionLabel, reasonText, riskLevel, segmentLabel } from '../flow';

const TEXT = {
  tr: {
    aria: 'Risk göstergesi', none: 'Henüz ölçüm yok', sms: ' · SMS doğrulandı', hide: 'Karar panelini gizle', show: 'Karar paneli',
    head: ['Segment', 'Davranış', 'Kural', 'Toplam', 'Karar'], noProfile: 'profil yok', reasons: 'Nedenler',
    noReasons: 'Belirgin bir sapma ya da kural yok.',
    thresholds: (s, b) => `Eşikler: ${s} ve üstü şüpheli, ${b} ve üstü reddedildi.`,
  },
  en: {
    aria: 'Risk gauge', none: 'No measurement yet', sms: ' · SMS verified', hide: 'Hide decision panel', show: 'Decision panel',
    head: ['Segment', 'Behaviour', 'Rules', 'Total', 'Decision'], noProfile: 'no profile', reasons: 'Reasons',
    noReasons: 'No notable deviation or rule.',
    thresholds: (s, b) => `Thresholds: ${s} and above is suspicious, ${b} and above is rejected.`,
  },
};

// Yalnızca demo modunda: GET /bank-sessions/{id}/risk cevabı. Üstte son risk skoru (0–1000) ve
// uygulanan karar, açılınca karar paneli. Ölçüm yokken karar da gösterilmez: "Kimlik doğrulandı"
// yanıltıcı olurdu.
function RiskGauge({ risk }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const [open, setOpen] = useState(false);
  const score = typeof risk?.score === 'number' ? risk.score : null;
  const level = riskLevel(risk) ?? 'none';

  return (
    <section className={`risk-gauge risk-${level}`} aria-label={t.aria}>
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
        {actionLabel(risk?.action, lang) ?? t.none}
        {risk?.stepUpPassed && <span className="risk-verified">{t.sms}</span>}
      </p>
      {score !== null && (
        <>
          <button type="button" className="btn-link risk-toggle" aria-expanded={open} onClick={() => setOpen(!open)}>
            {open ? t.hide : t.show}
          </button>
          {open && <DecisionPanel risk={risk} t={t} lang={lang} />}
        </>
      )}
    </section>
  );
}

// Segment segment risk ve eşiklerin verdiği karar, ardından nedenler (nedenlerin metni sunucudan, Türkçe)
function DecisionPanel({ risk, t, lang }) {
  return (
    <div className="risk-panel">
      <table className="risk-segments">
        <thead>
          <tr>{t.head.map((h) => <th key={h} scope="col">{h}</th>)}</tr>
        </thead>
        <tbody>
          {risk.segments.map((s) => (
            <tr key={s.segment}>
              <th scope="row">{segmentLabel(s.segment, lang)}</th>
              <td>{s.segmentRisk ?? (s.profileStatus === 'ENROLLING' ? t.noProfile : '—')}</td>
              <td>{s.rulePoints > 0 ? `+${s.rulePoints}` : '0'}</td>
              <td><strong>{s.riskScore}</strong></td>
              <td>{actionLabel(s.action, lang)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="risk-panel-title">{t.reasons}</p>
      {risk.reasons.length > 0
        ? <ul>{risk.reasons.map((r) => <li key={`${r.kind}-${r.segments?.join() ?? ''}-${r.feature ?? r.rule ?? ''}`}>{reasonText(r, lang)}</li>)}</ul>
        : <p className="risk-panel-note">{t.noReasons}</p>}
      <p className="risk-panel-note">{t.thresholds(risk.stepUpAt, risk.blockAt)}</p>
    </div>
  );
}

export default RiskGauge;
