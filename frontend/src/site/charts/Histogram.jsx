import { useId } from 'react';
import { formatPercent, useWidth } from './useWidth';
import { useLang, useText } from '../../i18n/language';
import { STATS_TEXT } from '../statsText';


const HEIGHT = 240;
const M = { top: 28, right: 12, bottom: 30, left: 40 };

/**
 * Son risk dağılımı: her kutuda grubun oturumlarının yüzdesi (gruplar farklı büyüklükte). Eşikler
 * kesikli çizgi. series: [{ key, label, className, counts: [n…], total }]
 */
function Histogram({ series, binWidth, binCount, max, thresholds }) {
  const tx = useText(STATS_TEXT);
  const { lang } = useLang();
  const [ref, width] = useWidth();
  const id = useId();
  const plotW = width - M.left - M.right;
  const plotH = HEIGHT - M.top - M.bottom;
  const shares = series.map((s) => s.counts.map((n) => (s.total > 0 ? (n / s.total) * 100 : 0)));
  const peak = Math.max(10, ...shares.flat());
  const yMax = Math.ceil(peak / 10) * 10;
  const y = (pct) => M.top + plotH - (pct / yMax) * plotH;
  const x = (risk) => M.left + (risk / max) * plotW;
  const slot = plotW / binCount;
  const gap = Math.min(6, slot * 0.2);
  const barW = (slot - gap) / series.length;
  const yTicks = [0, yMax / 2, yMax];
  const labelEvery = width < 420 ? 2 : 1;

  return (
    <figure className="chart" ref={ref}>
      <svg width={width} height={HEIGHT} role="img" aria-labelledby={`${id}-t`}>
        <title id={`${id}-t`}>{tx.histChartTitle}</title>
        {yTicks.map((t) => (
          <g key={t}>
            <line className="chart-grid" x1={M.left} x2={width - M.right} y1={y(t)} y2={y(t)} />
            <text className="chart-tick" x={M.left - 8} y={y(t)} dy="0.32em" textAnchor="end">{formatPercent(t, lang)}</text>
          </g>
        ))}
        {series.map((s, si) => s.counts.map((n, bi) => {
          const h = M.top + plotH - y(shares[si][bi]);
          return (
            <rect key={`${s.key}-${bi}`} className={`chart-bar ${s.className}`} rx="2"
              x={M.left + bi * slot + gap / 2 + si * barW} y={y(shares[si][bi])}
              width={Math.max(1, barW - 1)} height={Math.max(0, h)} />
          );
        }))}
        <line className="chart-axis" x1={M.left} x2={width - M.right} y1={M.top + plotH} y2={M.top + plotH} />
        {Array.from({ length: binCount + 1 }, (_, i) => i).filter((i) => i % labelEvery === 0).map((i) => (
          <text key={i} className="chart-tick" x={x(i * binWidth)} y={HEIGHT - 10} textAnchor="middle">{i * binWidth}</text>
        ))}
        {[
          { at: thresholds.stepUpAt, label: tx.suspicious(thresholds.stepUpAt), className: 'chart-threshold-warning' },
          { at: thresholds.blockAt, label: tx.reject(thresholds.blockAt), className: 'chart-threshold-danger' },
        ].map((t) => (
          <g key={t.at} className={t.className}>
            <line className="chart-threshold" x1={x(t.at)} x2={x(t.at)} y1={M.top - 6} y2={M.top + plotH} />
            <text className="chart-threshold-label" x={x(t.at) + 4} y={M.top - 10}>{t.label}</text>
          </g>
        ))}
      </svg>
      <table className="visually-hidden">
        <caption>{tx.histCaption}</caption>
        <thead>
          <tr><th scope="col">Risk</th>{series.map((s) => <th key={s.key} scope="col">{s.label}</th>)}</tr>
        </thead>
        <tbody>
          {Array.from({ length: binCount }, (_, bi) => (
            <tr key={bi}>
              <th scope="row">{bi * binWidth}–{bi === binCount - 1 ? max : (bi + 1) * binWidth - 1}</th>
              {series.map((s, si) => <td key={s.key}>{formatPercent(shares[si][bi], lang)}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </figure>
  );
}

export default Histogram;
