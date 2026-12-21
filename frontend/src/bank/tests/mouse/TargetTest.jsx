import { useEffect, useState } from 'react';
import { useText } from '../../../i18n/language';
import MouseArena from './MouseArena';
import MouseTestFrame from './MouseTestFrame';
import { ARENA, TARGETS, isHit } from './mouse';
import { MouseEventType } from './recorder';

/**
 * Hedef tıklama (MOUSE_TARGET): sabit 800×500 alanda 10 daire sırayla belirir; her biri bir öncekine basılınca
 * (pointerdown, hedefin içinde) görünür. Sıra, boyut ve uzaklıklar herkes için aynı (mouse.js TARGETS).
 * Hedefin dışına basmak kaçırma olarak kaydedilir, hedef yerinde kalır.
 */
const TEXT = {
  tr: {
    title: 'Hedef tıklama',
    intro: (n) => <>Alanda sırayla <strong>{n} daire</strong> belirecek. Her daireye <strong>hızlı ve doğru</strong> tıklayın; tıkladığınız anda sıradaki belirir.</>,
    rules: ['İlk daire alanın ortasında: oradan başlayın.', 'Iskalarsanız sorun değil; daire yerinde kalır, yeniden tıklayın.'],
    done: 'Tamamlandı. “Devam” ile geçebilirsiniz.',
    progress: (i, n) => `Hedef ${i}/${n}`,
    area: 'Hedef tıklama alanı',
  },
  en: {
    title: 'Target clicking',
    intro: (n) => <><strong>{n} circles</strong> will appear in the area one after another. Click each circle <strong>quickly and accurately</strong>; the next one appears as soon as you click.</>,
    rules: ['The first circle is in the middle of the area: start from there.', 'If you miss, that’s fine; the circle stays where it is, click it again.'],
    done: 'Done. You can move on with “Continue”.',
    progress: (i, n) => `Target ${i}/${n}`,
    area: 'Target clicking area',
  },
};

function TargetTest({ index, total, busy, askDevice = true, onComplete }) {
  const t = useText(TEXT);
  return (
    <MouseTestFrame task="MOUSE_TARGET" title={t.title} index={index} total={total} busy={busy}
      askDevice={askDevice} onComplete={onComplete}
      instructions={(
        <>
          <p>{t.intro(TARGETS.length)}</p>
          <ul>{t.rules.map((rule) => <li key={rule}>{rule}</li>)}</ul>
        </>
      )}>
      {(ctx) => <TargetBoard {...ctx} t={t} />}
    </MouseTestFrame>
  );
}

function TargetBoard({ recorder, device, onDone, t }) {
  const [current, setCurrent] = useState(0);
  const done = current >= TARGETS.length;
  // Alanın efekti (MOUSE_DEVICE) önce çalışır: ilk hedef ondan sonra kaydedilir
  useEffect(() => recorder.once(MouseEventType.TARGET_SHOWN, 0), [recorder]);

  function handleDown(point) {
    if (done) return;
    if (!isHit(point, TARGETS[current])) {
      recorder.add(MouseEventType.TARGET_MISS, current);
      return;
    }
    recorder.add(MouseEventType.TARGET_HIT, current);
    const next = current + 1;
    setCurrent(next);
    if (next < TARGETS.length) recorder.add(MouseEventType.TARGET_SHOWN, next);
    else onDone();
  }

  const target = TARGETS[current];
  return (
    <div className="mouse-test">
      <p className="mouse-status" aria-live="polite">
        {done ? t.done : t.progress(current + 1, TARGETS.length)}
      </p>
      <MouseArena recorder={recorder} size={ARENA} device={device} label={t.area} onDown={handleDown}>
        {!done && (
          <div className="mouse-target" data-testid="mouse-target" data-index={current}
            style={{ left: target.x - target.d / 2, top: target.y - target.d / 2, width: target.d, height: target.d }} />
        )}
      </MouseArena>
    </div>
  );
}

export default TargetTest;
