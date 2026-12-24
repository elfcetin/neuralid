import { useId } from 'react';
import { useWidth } from './useWidth';
import { useText } from '../../i18n/language';
import { STATS_TEXT } from '../statsText';


const HEIGHT = 200;
const M = { top: 16, right: 12, bottom: 30, left: 44 };

// Temsili veri: gerçek bir kişinin değil. Şifre gibi kısa bir dizide tuşlar arası süre (ms).
const PROFILE = [142, 118, 165, 98, 131, 210, 124, 109, 152, 137, 175, 116];
const SPREAD = [22, 18, 26, 15, 20, 34, 19, 16, 24, 21, 28, 18];
const SAME_PERSON = [150, 112, 171, 104, 126, 224, 131, 101, 147, 144, 168, 121];
const OTHER_PERSON = [96, 188, 102, 160, 214, 120, 176, 151, 92, 205, 131, 174];

/**
 * Yazma ritmi örneği: profilin ortalaması ve yayılımı (bant), aynı kişinin yeni bir denemesi ve başka
 * birinin denemesi. Açıkça temsili olarak etiketlenir.
 */
function RhythmChart() {
  const tx = useText(STATS_TEXT);
  const [ref, width] = useWidth();
  const id = useId();
  const plotW = width - M.left - M.right;
  const plotH = HEIGHT - M.top - M.bottom;
  const yMin = 50;
  const yMax = 250;
  const x = (i) => M.left + (i / (PROFILE.length - 1)) * plotW;
  const y = (ms) => M.top + plotH - ((ms - yMin) / (yMax - yMin)) * plotH;
  const line = (values) => values.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ');
  const band = `${PROFILE.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v + SPREAD[i]).toFixed(1)}`).join(' ')} ${
    PROFILE.map((v, i) => i).reverse().map((i) => `L${x(i).toFixed(1)},${y(PROFILE[i] - SPREAD[i]).toFixed(1)}`).join(' ')} Z`;

  return (
    <figure className="chart" ref={ref}>
      <svg width={width} height={HEIGHT} role="img" aria-labelledby={`${id}-t`}>
        <title id={`${id}-t`}>{tx.rhythmChartTitle}</title>
        {[100, 150, 200].map((t) => (
          <g key={t}>
            <line className="chart-grid" x1={M.left} x2={width - M.right} y1={y(t)} y2={y(t)} />
            <text className="chart-tick" x={M.left - 8} y={y(t)} dy="0.32em" textAnchor="end">{t} ms</text>
          </g>
        ))}
        <path className="chart-band" d={band} />
        <path className="chart-line chart-line-profile" d={line(PROFILE)} />
        <path className="chart-line chart-line-genuine" d={line(SAME_PERSON)} />
        <path className="chart-line chart-line-attacker" d={line(OTHER_PERSON)} />
        <line className="chart-axis" x1={M.left} x2={width - M.right} y1={M.top + plotH} y2={M.top + plotH} />
        <text className="chart-tick" x={M.left} y={HEIGHT - 10}>{tx.firstKey}</text>
        <text className="chart-tick" x={width - M.right} y={HEIGHT - 10} textAnchor="end">{tx.nthKey(PROFILE.length)}</text>
      </svg>
      <ul className="chart-legend">
        <li><span className="chart-swatch chart-swatch-band" aria-hidden="true" />{tx.band}</li>
        <li><span className="chart-swatch chart-genuine" aria-hidden="true" />{tx.sameNew}</li>
        <li><span className="chart-swatch chart-attacker" aria-hidden="true" />{tx.someoneElse}</li>
      </ul>
    </figure>
  );
}

export default RhythmChart;
