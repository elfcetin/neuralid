import { useId } from 'react';
import { useWidth } from './useWidth';

const BAR = 12;
const ROW = 26;
const HEAD = 24;

/**
 * Profil karşılaştırması: segment (test) başına ortalama Scaled Manhattan skoru; eşik kesikli çizgi.
 * Eşiğin altı profile uyumlu sayılır. segments: [{ key, label, rows: [{ key, label, className, value|null }] }]
 */
function SegmentScores({ segments, threshold }) {
  const [ref, width] = useWidth();
  const id = useId();
  const labelW = width < 420 ? 96 : 128;
  const valueW = 44;
  const plotW = width - labelW - valueW;
  const values = segments.flatMap((s) => s.rows.map((r) => r.value)).filter((v) => v != null);
  const max = Math.max(threshold * 2, ...values) * 1.05;
  const x = (v) => labelW + (v / max) * plotW;
  const heights = segments.map((s) => HEAD + s.rows.length * ROW);
  const offsets = heights.map((_, i) => heights.slice(0, i).reduce((a, b) => a + b, 0));
  const height = heights.reduce((a, b) => a + b, 0) + 8;

  return (
    <figure className="chart" ref={ref}>
      <svg width={width} height={height} role="img" aria-labelledby={`${id}-t`}>
        <title id={`${id}-t`}>Test başına ortalama davranış skoru; eşik {threshold}</title>
        {segments.map((segment, si) => {
          const y0 = offsets[si];
          return (
            <g key={segment.key}>
              <text className="chart-label chart-label-strong" x={0} y={y0 + 15}>{segment.label}</text>
              {segment.rows.map((row, ri) => {
                const y = y0 + HEAD + ri * ROW;
                return (
                  <g key={row.key}>
                    <text className="chart-label" x={0} y={y + BAR / 2} dy="0.32em">{row.label}</text>
                    <rect className="chart-track" x={labelW} y={y} width={plotW} height={BAR} rx={BAR / 2} />
                    {row.value != null
                      ? (
                        <>
                          <rect className={`chart-bar ${row.className}`} x={labelW} y={y} width={Math.max(2, x(row.value) - labelW)}
                            height={BAR} rx={BAR / 2} />
                          <text className="chart-value" x={width} y={y + BAR / 2} dy="0.32em" textAnchor="end">
                            {row.value.toLocaleString('tr-TR', { maximumFractionDigits: 2 })}
                          </text>
                        </>
                      )
                      : <text className="chart-muted" x={labelW + 8} y={y + BAR / 2} dy="0.32em">5 kişiden az, gösterilmiyor</text>}
                  </g>
                );
              })}
            </g>
          );
        })}
        <g className="chart-threshold-warning">
          <line className="chart-threshold" x1={x(threshold)} x2={x(threshold)} y1={HEAD - 6} y2={height - 6} />
        </g>
      </svg>
      <p className="chart-note">
        Kesikli çizgi doğrulama eşiği ({threshold.toLocaleString('tr-TR')}): skor bunun altındaysa davranış
        hesabın profiline uyumlu sayılır. Düşük skor = profile yakın.
      </p>
      <table className="visually-hidden">
        <caption>Test başına ortalama davranış skoru</caption>
        <tbody>
          {segments.flatMap((s) => s.rows.map((r) => (
            <tr key={`${s.key}-${r.key}`}><th scope="row">{s.label}, {r.label}</th><td>{r.value ?? 'gösterilmiyor'}</td></tr>
          )))}
        </tbody>
      </table>
    </figure>
  );
}

export default SegmentScores;
