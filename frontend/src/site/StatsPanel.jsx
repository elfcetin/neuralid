import { useEffect, useState } from 'react';
import { segmentLabel } from '../bank/flow';
import { getPublicStats } from '../services/publicApi';
import { AlertIcon } from '../ui/icons';
import DecisionBars from './charts/DecisionBars';
import Histogram from './charts/Histogram';
import RhythmChart from './charts/RhythmChart';
import SegmentScores from './charts/SegmentScores';
import { formatPercent } from './charts/useWidth';

export const SYNTHETIC_NOTE = 'Sentetik veri: Sistemin nasıl çalıştığını göstermek için üretilmiş simüle kullanıcılardan oluşur.';

const GROUPS = Object.freeze({
  GENUINE: { label: 'Gerçek kullanıcı', className: 'chart-genuine' },
  ATTACKER: { label: 'Saldırgan', className: 'chart-attacker' },
});

const number = (n) => n.toLocaleString('tr-TR');

/**
 * Herkese açık istatistikler (GET /public/stats). Sunucu yalnızca toplu sayılar verir ve 5 kişiden az
 * grupları gizler; panel gizlenen grubu "gösterilmiyor" diye belirtir. Veri sentetikse ya da sentetik
 * içeriyorsa üstteki not her durumda görünür ve kapatılamaz.
 */
function StatsPanel() {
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
      {stats && <DataSourceNote source={stats.dataSource} />}
      {status === 'loading' && <StatsSkeleton />}
      {status === 'error' && (
        <div className="empty-state stats-empty" role="alert">
          <span className="stats-empty-icon" aria-hidden="true"><AlertIcon size={22} /></span>
          <p className="empty-state-title">İstatistikler şu anda yüklenemedi.</p>
          <p className="empty-state-text">Sunucuya ulaşılamadı. Biraz sonra tekrar deneyin.</p>
          <button type="button" className="btn btn-ghost btn-small stats-retry" onClick={retry}>Tekrar dene</button>
        </div>
      )}
      {status === 'ready' && (stats.enoughData ? <StatsBody stats={stats} /> : <NotEnoughData minGroupSize={stats.minGroupSize} />)}
      <section className="card stats-card" aria-labelledby="rhythm-title">
        <header className="stats-card-head">
          <h3 id="rhythm-title">Yazma ritmi nasıl karşılaştırılır?</h3>
          <span className="badge badge-neutral">Temsili örnek</span>
        </header>
        <p className="stats-card-lead">
          Bir şifreyi yazarken tuşlar arasında geçen süreler kişiye özgü bir ritim oluşturur. Profil, kişinin
          önceki oturumlarından çıkarılır; yeni bir deneme bu bantla karşılaştırılır.
        </p>
        <RhythmChart />
        <p className="chart-note">Bu grafik gerçek bir kişinin verisi değildir; yöntemi anlatmak için çizilmiştir.</p>
      </section>
    </div>
  );
}

function DataSourceNote({ source }) {
  if (source === 'synthetic' || source === 'mixed') {
    return (
      <div className="data-source-note" role="note" data-source={source}>
        <span className="data-source-icon" aria-hidden="true"><AlertIcon size={18} /></span>
        <p>
          <strong>{SYNTHETIC_NOTE}</strong>
          {source === 'mixed' && ' Bu panel gerçek katılımcı verisiyle sentetik verinin karışımını gösteriyor.'}
        </p>
      </div>
    );
  }
  return <p className="data-source-real" data-source={source}>Kaynak: çalışmaya katılan gerçek katılımcılar.</p>;
}

function NotEnoughData({ minGroupSize }) {
  return (
    <div className="empty-state stats-empty">
      <StatsEmptyArt />
      <p className="empty-state-title">Henüz gösterilecek kadar veri yok.</p>
      <p className="empty-state-text">
        Gizlilik için {minGroupSize} kişiden azından oluşan gruplar gösterilmez. Katılım arttıkça grafikler
        burada belirecek.
      </p>
    </div>
  );
}

function StatsSkeleton() {
  return (
    <div className="stats-skeleton" aria-label="İstatistikler yükleniyor">
      {[0, 1, 2, 3].map((i) => <div key={i} className="stats-skeleton-tile" />)}
      <div className="stats-skeleton-chart" />
    </div>
  );
}

function StatsBody({ stats }) {
  const { totals, groups, riskHistogram, thresholds, segments, minGroupSize } = stats;
  const visible = groups.filter((g) => !g.suppressed);
  const hidden = groups.filter((g) => g.suppressed);
  const byKind = Object.fromEntries(groups.map((g) => [g.group, g]));
  const rate = (group, keys) => (group && !group.suppressed && group.sessions > 0
    ? formatPercent((keys.reduce((sum, k) => sum + group.decisions[k], 0) / group.sessions) * 100)
    : null);

  const series = visible.map((g) => ({
    key: g.group, label: GROUPS[g.group].label, className: GROUPS[g.group].className,
    counts: g.riskHistogram, total: g.sessions,
  }));

  return (
    <>
      <dl className="stats-tiles">
        <Tile label="Katılımcı" value={number(totals.participants)} />
        <Tile label="Oturum" value={number(totals.sessions)} hint={`${number(totals.assessedSessions)} tanesinde karar var`} />
        <Tile label="Gerçek kullanıcı doğrulandı" value={rate(byKind.GENUINE, ['allow'])}
          hint="Hesap sahibinin kendi oturumları" />
        <Tile label="Saldırgan yakalandı" value={rate(byKind.ATTACKER, ['stepUp', 'block'])}
          hint="Şüpheli ya da reddedildi" />
      </dl>

      {hidden.length > 0 && (
        <p className="stats-hidden-note">
          {hidden.map((g) => GROUPS[g.group].label).join(' ve ')} grubu {minGroupSize} kişiden az olduğu için
          gösterilmiyor.
        </p>
      )}

      <div className="stats-grid">
        <section className="card stats-card stats-card-wide" aria-labelledby="hist-title">
          <header className="stats-card-head">
            <h3 id="hist-title">Risk skoru dağılımı</h3>
          </header>
          <p className="stats-card-lead">
            Her oturumun son risk skoru (0–1000). Gerçek kullanıcıların düşük, saldırganların yüksek
            tarafta toplanması beklenir.
          </p>
          {series.length > 0
            ? (
              <>
                <Histogram series={series} binWidth={riskHistogram.binWidth} binCount={riskHistogram.binCount}
                  max={riskHistogram.max} thresholds={thresholds} />
                <ul className="chart-legend">
                  {series.map((s) => <li key={s.key}><span className={`chart-swatch ${s.className}`} aria-hidden="true" />{s.label} ({number(s.total)} oturum)</li>)}
                </ul>
              </>
            )
            : <p className="chart-empty">Gösterilecek grup yok.</p>}
        </section>

        <section className="card stats-card" aria-labelledby="decision-title">
          <header className="stats-card-head">
            <h3 id="decision-title">Karar oranları</h3>
          </header>
          <p className="stats-card-lead">Oturumların son kararı, gruba göre.</p>
          {visible.length > 0
            ? <DecisionBars rows={visible.map((g) => ({ key: g.group, label: GROUPS[g.group].label, decisions: g.decisions, total: g.sessions }))} />
            : <p className="chart-empty">Gösterilecek grup yok.</p>}
        </section>

        <section className="card stats-card" aria-labelledby="segment-title">
          <header className="stats-card-head">
            <h3 id="segment-title">Test başına profil uyumu</h3>
          </header>
          <p className="stats-card-lead">Profil oluştuktan sonra her testte ölçülen ortalama davranış skoru.</p>
          {segments.length > 0
            ? (
              <SegmentScores threshold={thresholds.verificationThreshold}
                segments={segments.map((s) => ({
                  key: s.segment,
                  label: segmentLabel(s.segment),
                  rows: s.groups.map((g) => ({
                    key: g.group, label: GROUPS[g.group].label, className: GROUPS[g.group].className,
                    value: g.suppressed ? null : g.meanBehaviorScore,
                  })),
                }))} />
            )
            : <p className="chart-empty">Henüz profil karşılaştırması yok: profil için kişi başına 5 oturum gerekir.</p>}
        </section>
      </div>

      <p className="stats-footnote">
        Yalnızca toplu sayılar gösterilir; {minGroupSize} kişiden azından oluşan gruplar gizlenir.
        Güncelleme: {new Date(stats.generatedAt).toLocaleString('tr-TR', { dateStyle: 'medium', timeStyle: 'short' })}.
      </p>
    </>
  );
}

function Tile({ label, value, hint }) {
  return (
    <div className="stats-tile">
      <dt>{label}</dt>
      <dd className="stats-tile-value">{value ?? '—'}</dd>
      <dd className="stats-tile-hint">{value == null ? 'Yetersiz veri' : hint}</dd>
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
