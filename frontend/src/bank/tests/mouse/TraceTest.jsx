import { useRef, useState } from 'react';
import { useText } from '../../../i18n/language';
import MouseArena from './MouseArena';
import MouseTestFrame from './MouseTestFrame';
import { ARENA, TRACE, TRACE_PATH, distance, traceDone, traceStep } from './mouse';
import { MouseEventType } from './recorder';

const POINTS = TRACE_PATH.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`);
const START = TRACE_PATH[0];
const END = TRACE_PATH.at(-1);

/**
 * Çizgi takibi (MOUSE_TRACE): sabit kıvrımlı yol (mouse.js TRACE_PATH). Katılımcı "Başla" dairesine basılı
 * tutar, bırakmadan yolu "Bitiş"e kadar izler. İlerleme yalnızca yola yakınken artar (kestirme sayılmaz).
 * Yoldan çok uzaklaşırsa nazik bir uyarı çıkar, test sürer. Bitişten önce bırakırsa kaldığı yerden (koyu
 * çizginin ucu) yeniden basıp devam eder.
 */
const TEXT = {
  tr: {
    title: 'Çizgi takibi',
    intro: <><strong>Başla</strong> dairesine basılı tutun ve düğmeyi bırakmadan kıvrımlı çizgiyi <strong>Bitiş</strong>e kadar izleyin.</>,
    rules: ['Her zamanki hızınızda; çizginin biraz dışına çıkmak sorun değil.', 'Erken bırakırsanız kaldığınız yerden basılı tutup devam edebilirsiniz.'],
    status: {
      idle: '“Başla” dairesine basılı tutun ve çizgiyi bitişe kadar izleyin.',
      tracing: 'Bırakmadan devam edin.',
      paused: 'Bitişe varmadan bıraktınız. Koyu çizginin ucuna basılı tutarak kaldığınız yerden devam edin.',
      done: 'Tamamlandı. “Devam” ile geçebilirsiniz.',
      hintStart: 'Başlamak için “Başla” dairesinin üstüne basın.',
      hintResume: 'Koyu çizginin ucuna basılı tutun.',
    },
    area: 'Çizgi takibi alanı', start: 'Başla', end: 'Bitiş',
    off: 'Yoldan biraz uzaklaştınız; çizgiye dönüp devam edin. Test sürüyor.',
  },
  en: {
    title: 'Line tracing',
    intro: <>Press and hold on the <strong>Start</strong> circle and, without letting go, follow the curved line to <strong>End</strong>.</>,
    rules: ['At your normal speed; going slightly off the line is fine.', 'If you let go early, press and hold where you stopped to carry on.'],
    status: {
      idle: 'Press and hold on the “Start” circle and follow the line to the end.',
      tracing: 'Keep going without letting go.',
      paused: 'You let go before the end. Press and hold on the end of the dark line to carry on from there.',
      done: 'Done. You can move on with “Continue”.',
      hintStart: 'To begin, press on the “Start” circle.',
      hintResume: 'Press and hold on the end of the dark line.',
    },
    area: 'Line tracing area', start: 'Start', end: 'End',
    off: 'You have moved a little off the path; go back to the line and carry on. The test is still running.',
  },
};

function TraceTest({ index, total, busy, askDevice = false, onComplete }) {
  const t = useText(TEXT);
  return (
    <MouseTestFrame task="MOUSE_TRACE" title={t.title} index={index} total={total} busy={busy}
      askDevice={askDevice} onComplete={onComplete}
      instructions={(
        <>
          <p>{t.intro}</p>
          <ul>{t.rules.map((rule) => <li key={rule}>{rule}</li>)}</ul>
        </>
      )}>
      {(ctx) => <TraceBoard {...ctx} t={t} />}
    </MouseTestFrame>
  );
}

function TraceBoard({ recorder, device, onDone, t }) {
  const [progress, setProgress] = useState(0);
  const [phase, setPhase] = useState('idle'); // idle | tracing | paused | done
  const [off, setOff] = useState(false);
  const [hint, setHint] = useState(false);
  const live = useRef({ tracing: false, progress: 0, off: false });

  function handleDown(point) {
    const s = live.current;
    if (phase === 'done') return;
    const anchor = TRACE_PATH[s.progress];
    const reach = s.progress === 0 ? TRACE.startRadius : TRACE.onPath + 10;
    if (distance(point, anchor) > reach) {
      setHint(true);
      return;
    }
    s.tracing = true;
    setHint(false);
    setPhase('tracing');
    recorder.add(MouseEventType.TRACE_START, s.progress);
  }

  function handleMove(point) {
    const s = live.current;
    if (!s.tracing) return;
    const step = traceStep(point, s.progress);
    if (step.off !== s.off) {
      s.off = step.off;
      setOff(step.off);
      recorder.add(step.off ? MouseEventType.TRACE_OFF_PATH : MouseEventType.TRACE_BACK, s.progress);
    }
    if (step.progress !== s.progress) {
      s.progress = step.progress;
      setProgress(step.progress);
    }
    if (traceDone(s.progress)) {
      s.tracing = false;
      s.off = false;
      setOff(false);
      setPhase('done');
      recorder.add(MouseEventType.TRACE_END, s.progress);
      onDone();
    }
  }

  function handleUp() {
    const s = live.current;
    if (!s.tracing) return;
    s.tracing = false;
    s.off = false;
    setOff(false);
    setPhase('paused');
    recorder.add(MouseEventType.TRACE_RELEASE, s.progress);
  }

  let status = t.status.idle;
  if (phase === 'tracing') status = t.status.tracing;
  if (phase === 'paused') status = t.status.paused;
  if (phase === 'done') status = t.status.done;
  if (hint && phase !== 'tracing') {
    status = progress === 0 ? t.status.hintStart : t.status.hintResume;
  }

  return (
    <div className="mouse-test">
      <p className="mouse-status" aria-live="polite">{status}</p>
      <MouseArena recorder={recorder} size={ARENA} device={device} label={t.area}
        onDown={handleDown} onMove={handleMove} onUp={handleUp}>
        <svg className="trace-svg" width={ARENA.width} height={ARENA.height} viewBox={`0 0 ${ARENA.width} ${ARENA.height}`}
          aria-hidden="true">
          <polyline className="trace-band" points={POINTS.join(' ')} strokeWidth={TRACE.band} />
          <polyline className="trace-line" points={POINTS.join(' ')} />
          {progress > 0 && <polyline className="trace-done" data-testid="trace-done" points={POINTS.slice(0, progress + 1).join(' ')} />}
          <circle className="trace-start" cx={START.x} cy={START.y} r={TRACE.startRadius} />
          <text className="trace-label" x={START.x} y={START.y + 5}>{t.start}</text>
          <circle className="trace-end" cx={END.x} cy={END.y} r={TRACE.startRadius} />
          <text className="trace-label" x={END.x} y={END.y + 5}>{t.end}</text>
        </svg>
      </MouseArena>
      {off && (
        <p className="callout callout-warning mouse-off-path" role="status">
          {t.off}
        </p>
      )}
    </div>
  );
}

export default TraceTest;
