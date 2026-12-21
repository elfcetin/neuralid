import { useId } from 'react';
import { formatPercent, useWidth } from './useWidth';
import { useLang, useText } from '../../i18n/language';
import { STATS_TEXT } from '../statsText';


const ROW = 30;
const BAR = 14;
const LABEL = 128;

const DECISION_CLASSES = [
  { key: 'allow', className: 'chart-decision-allow' },
  { key: 'stepUp', className: 'chart-decision-stepup' },
  { key: 'block', className: 'chart-decision-block' },
];

// Son kararın dağılımı: grup başına %100 yığılmış çubuk. rows: [{ key, label, decisions, total }]
function DecisionBars({ rows }) {
  const tx = useText(STATS_TEXT);
  const { lang } = useLang();
  const DECISIONS = DECISION_CLASSES.map((d) => ({ ...d, label: tx.decisions[d.key] }));
  const [ref, width] = useWidth();
  const id = useId();
  const narrow = width < 420;
  const labelW = narrow ? 0 : LABEL;
  const plotW = width - labelW - 4;
  const rowH = narrow ? ROW + 16 : ROW;
  const height = rows.length * rowH;

  return (
    <figure className="chart" ref={ref}>
      <svg width={width} height={height} role="img" aria-labelledby={`${id}-t`}>
        <title id={`${id}-t`}>{tx.decisionChartTitle}</title>
        {rows.map((row, ri) => {
          let offset = 0;
          const top = ri * rowH + (narrow ? 18 : (ROW - BAR) / 2);
          return (
            <g key={row.key}>
              <text className="chart-label" x={0} y={narrow ? ri * rowH + 11 : top + BAR / 2} dy={narrow ? 0 : '0.32em'}>
                {row.label}
              </text>
              <rect className="chart-track" x={labelW} y={top} width={plotW} height={BAR} rx={BAR / 2} />
              {DECISIONS.map((d) => {
                const w = row.total > 0 ? (row.decisions[d.key] / row.total) * plotW : 0;
                const rect = <rect key={d.key} className={d.className} x={labelW + offset} y={top} width={w} height={BAR} />;
                offset += w;
                return rect;
              })}
            </g>
          );
        })}
      </svg>
      <ul className="chart-legend">
        {DECISIONS.map((d) => <li key={d.key}><span className={`chart-swatch ${d.className}`} aria-hidden="true" />{d.label}</li>)}
      </ul>
      <dl className="decision-figures">
        {rows.map((row) => (
          <div key={row.key}>
            <dt>{row.label}</dt>
            <dd>
              {DECISIONS.map((d) => `${formatPercent(row.total > 0 ? (row.decisions[d.key] / row.total) * 100 : 0, lang)} ${d.label.toLocaleLowerCase(lang)}`).join(' · ')}
            </dd>
          </div>
        ))}
      </dl>
    </figure>
  );
}

export default DecisionBars;
