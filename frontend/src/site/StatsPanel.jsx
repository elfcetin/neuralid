import { useEffect, useState } from 'react';
import { segmentLabel } from '../bank/flow';
import { useLang, useText } from '../i18n/language';
import { getPublicStats } from '../services/publicApi';
import { AlertIcon } from '../ui/icons';
import DecisionBars from './charts/DecisionBars';
import Histogram from './charts/Histogram';
import RhythmChart from './charts/RhythmChart';
import SegmentScores from './charts/SegmentScores';
import { formatPercent } from './charts/useWidth';
import { STATS_TEXT } from './statsText';

const GROUP_CLASS = Object.freeze({ GENUINE: 'chart-genuine', ATTACKER: 'chart-attacker' });

/**
 * Herkese açık istatistikler (GET /public/stats). Sunucu yalnızca toplu sayılar verir ve 5 kişiden az
 * grupları gizler; panel gizlenen grubu "gösterilmiyor" diye belirtir. Veri sentetikse ya da sentetik
 * içeriyorsa üstteki not her durumda görünür ve kapatılamaz.
 */
function StatsPanel() {
  const t = useText(STATS_TEXT);
  const [state, setState] = useState({ status: 'loading', stats: null });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let current = true;
    getPublicStats()
      .then((stats) => current && setState({ status: 'ready', stats }))
      .catch((err) => {
        console.warn('[StatsPanel] istatistikler okunamadı', err);
        if (current) setState({ status: 'error', stats: null });
      });
    return () => { current = false; };
  }, [attempt]);

  function retry() {
    setState({ status: 'loading', stats: null });
    setAttempt((n) => n + 1);
  }

  const { status, stats } = state;
  return (
    <div className="stats" aria-busy={status === 'loading'}>
      {stats && <DataSourceNote source={stats.dataSource} t={t} />}
      {status === 'loading' && <StatsSkeleton t={t} />}
      {status === 'error' && (
        <div className="empty-state stats-empty" role="alert">
          <span className="stats-empty-icon" aria-hidden="true"><AlertIcon size={22} /></span>
          <p className="empty-state-title">{t.loadErrorTitle}</p>
          <p className="empty-state-text">{t.loadErrorText}</p>
          <button type="button" className="btn btn-ghost btn-small stats-retry" onClick={retry}>{t.retry}</button>
        </div>
      )}
      {status === 'ready' && (stats.enoughData ? <StatsBody stats={stats} t={t} /> : <NotEnoughData minGroupSize={stats.minGroupSize} t={t} />)}
      <section className="card stats-card" aria-labelledby="rhythm-title">
        <header className="stats-card-head">
          <h3 id="rhythm-title">{t.rhythmTitle}</h3>
          <span className="badge badge-neutral">{t.sample}</span>
        </header>
        <p className="stats-card-lead">{t.rhythmLead}</p>
        <RhythmChart />
        <p className="chart-note">{t.rhythmNote}</p>
      </section>
    </div>
  );
}

function DataSourceNote({ source, t }) {
  if (source === 'synthetic' || source === 'mixed') {
    return (
      <div className="data-source-note" role="note" data-source={source}>
        <span className="data-source-icon" aria-hidden="true"><AlertIcon size={18} /></span>
        <p>
          <strong>{t.synthetic}</strong>
          {source === 'mixed' && t.mixed}
        </p>
      </div>
    );
  }
  return <p className="data-source-real" data-source={source}>{t.real}</p>;
}

function NotEnoughData({ minGroupSize, t }) {
  return (
    <div className="empty-state stats-empty">
      <StatsEmptyArt />
      <p className="empty-state-title">{t.notEnoughTitle}</p>
      <p className="empty-state-text">{t.notEnoughText(minGroupSize)}</p>
    </div>
  );
}

function StatsSkeleton({ t }) {
  return (
    <div className="stats-skeleton" aria-label={t.loading}>
      {[0, 1, 2, 3].map((i) => <div key={i} className="stats-skeleton-tile" />)}
      <div className="stats-skeleton-chart" />
    </div>
  );
}

function StatsBody({ stats, t }) {
  const { lang } = useLang();
  const number = (n) => n.toLocaleString(t.locale);
  const group = (kind) => ({ label: t.groups[kind], className: GROUP_CLASS[kind] });
  const { totals, groups, riskHistogram, thresholds, segments, minGroupSize } = stats;
  const visible = groups.filter((g) => !g.suppressed);
  const hidden = groups.filter((g) => g.suppressed);
  const byKind = Object.fromEntries(groups.map((g) => [g.group, g]));
  const rate = (g, keys) => (g && !g.suppressed && g.sessions > 0
    ? formatPercent((keys.reduce((sum, k) => sum + g.decisions[k], 0) / g.sessions) * 100, lang)
    : null);

  const series = visible.map((g) => ({
    key: g.group, ...group(g.group), counts: g.riskHistogram, total: g.sessions,
  }));

  return (
    <>
      <dl className="stats-tiles">
        <Tile label={t.participants} value={number(totals.participants)} t={t} />
        <Tile label={t.sessions} value={number(totals.sessions)} hint={t.assessed(number(totals.assessedSessions))} t={t} />
        <Tile label={t.genuineOk} value={rate(byKind.GENUINE, ['allow'])} hint={t.genuineHint} t={t} />
        <Tile label={t.attackerCaught} value={rate(byKind.ATTACKER, ['stepUp', 'block'])} hint={t.attackerHint} t={t} />
      </dl>

      {hidden.length > 0 && (
        <p className="stats-hidden-note">{t.hidden(hidden.map((g) => t.groups[g.group]), minGroupSize)}</p>
      )}

      <div className="stats-grid">
        <section className="card stats-card stats-card-wide" aria-labelledby="hist-title">
          <header className="stats-card-head">
            <h3 id="hist-title">{t.histTitle}</h3>
          </header>
          <p className="stats-card-lead">{t.histLead}</p>
          {series.length > 0
            ? (
              <>
                <Histogram series={series} binWidth={riskHistogram.binWidth} binCount={riskHistogram.binCount}
                  max={riskHistogram.max} thresholds={thresholds} />
                <ul className="chart-legend">
                  {series.map((s) => <li key={s.key}><span className={`chart-swatch ${s.className}`} aria-hidden="true" />{s.label} ({t.sessionCount(number(s.total))})</li>)}
                </ul>
              </>
            )
            : <p className="chart-empty">{t.noGroup}</p>}
        </section>

        <section className="card stats-card" aria-labelledby="decision-title">
          <header className="stats-card-head">
            <h3 id="decision-title">{t.decisionTitle}</h3>
          </header>
          <p className="stats-card-lead">{t.decisionLead}</p>
          {visible.length > 0
            ? <DecisionBars rows={visible.map((g) => ({ key: g.group, label: t.groups[g.group], decisions: g.decisions, total: g.sessions }))} />
            : <p className="chart-empty">{t.noGroup}</p>}
        </section>

        <section className="card stats-card" aria-labelledby="segment-title">
          <header className="stats-card-head">
            <h3 id="segment-title">{t.segmentTitle}</h3>
          </header>
          <p className="stats-card-lead">{t.segmentLead}</p>
          {segments.length > 0
            ? (
              <SegmentScores threshold={thresholds.verificationThreshold}
                segments={segments.map((s) => ({
                  key: s.segment,
                  label: segmentLabel(s.segment, lang),
                  rows: s.groups.map((g) => ({
                    key: g.group, ...group(g.group),
                    value: g.suppressed ? null : g.meanBehaviorScore,
                  })),
                }))} />
            )
            : <p className="chart-empty">{t.noSegments(5)}</p>}
        </section>
      </div>

      <p className="stats-footnote">
        {t.footnote(minGroupSize, new Date(stats.generatedAt).toLocaleString(t.locale, { dateStyle: 'medium', timeStyle: 'short' }))}
      </p>
    </>
  );
}

function Tile({ label, value, hint, t }) {
  return (
    <div className="stats-tile">
      <dt>{label}</dt>
      <dd className="stats-tile-value">{value ?? '—'}</dd>
      <dd className="stats-tile-hint">{value == null ? t.insufficient : hint}</dd>
    </div>
  );
}

function StatsEmptyArt() {
  return (
    <svg className="empty-state-art" width="96" height="72" viewBox="0 0 96 72" aria-hidden="true" focusable="false">
      <rect x="8" y="10" width="80" height="52" rx="12" className="art-surface" />
      <rect x="22" y="40" width="10" height="12" rx="3" className="art-line" />
      <rect x="38" y="32" width="10" height="20" rx="3" className="art-line art-line-soft" />
      <rect x="54" y="24" width="10" height="28" rx="3" className="art-line" />
      <circle cx="72" cy="24" r="7" className="art-accent" />
    </svg>
  );
}

export default StatsPanel;
