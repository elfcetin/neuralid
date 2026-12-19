import { useEffect, useState } from 'react';
import MouseArena from './MouseArena';
import MouseTestFrame from './MouseTestFrame';
import { ARENA, TARGETS, isHit } from './mouse';
import { MouseEventType } from './recorder';

/**
 * Hedef tıklama (MOUSE_TARGET): sabit 800×500 alanda 15 daire sırayla belirir; her biri bir öncekine basılınca
 * (pointerdown, hedefin içinde) görünür. Sıra, boyut ve uzaklıklar herkes için aynı (mouse.js TARGETS).
 * Hedefin dışına basmak kaçırma olarak kaydedilir, hedef yerinde kalır.
 */
function TargetTest({ index, total, busy, askDevice = true, onComplete }) {
  return (
    <MouseTestFrame task="MOUSE_TARGET" title="Hedef tıklama" index={index} total={total} busy={busy}
      askDevice={askDevice} onComplete={onComplete}
      instructions={(
        <>
          <p>
            Alanda sırayla <strong>{TARGETS.length} daire</strong> belirecek. Her daireye{' '}
            <strong>hızlı ve doğru</strong> tıklayın; tıkladığınız anda sıradaki belirir.
          </p>
          <ul>
            <li>İlk daire alanın ortasında: oradan başlayın.</li>
            <li>Iskalarsanız sorun değil; daire yerinde kalır, yeniden tıklayın.</li>
          </ul>
        </>
      )}>
      {(ctx) => <TargetBoard {...ctx} />}
    </MouseTestFrame>
  );
}

function TargetBoard({ recorder, device, onDone }) {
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
        {done ? 'Tamamlandı. “Devam” ile geçebilirsiniz.' : `Hedef ${current + 1}/${TARGETS.length}`}
      </p>
      <MouseArena recorder={recorder} size={ARENA} device={device} label="Hedef tıklama alanı" onDown={handleDown}>
        {!done && (
          <div className="mouse-target" data-testid="mouse-target" data-index={current}
            style={{ left: target.x - target.d / 2, top: target.y - target.d / 2, width: target.d, height: target.d }} />
        )}
      </MouseArena>
    </div>
  );
}

export default TargetTest;
