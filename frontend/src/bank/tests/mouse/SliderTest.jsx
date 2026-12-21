import { useEffect, useRef, useState } from 'react';
import MouseArena from './MouseArena';
import MouseTestFrame from './MouseTestFrame';
import { SLIDER, SLIDER_ARENA, SLIDER_TARGETS, distance, inConfirm, sliderValue, sliderX } from './mouse';
import { MouseEventType } from './recorder';

/**
 * Slider (MOUSE_SLIDER): 3 deneme. Her denemede bir hedef değer yazar; tutamaç 0'dan başlar, katılımcı onu
 * sürükleyip bırakır. Bıraktıktan sonra yeniden tutup düzeltebilir (bırakma sonrası düzeltme ölçülür); denemeyi
 * alanın içindeki "Tamam" bitirir ve sıradaki hemen başlar (gecikme yok). "Tamam" ilk bırakıştan sonra açılır.
 * Hedefler herkes için aynı sırada (mouse.js SLIDER_TARGETS). Tutamaç ve "Tamam" tarayıcının kendi denetimleri
 * değil: boyutu ve davranışı her tarayıcıda aynı olsun, basışları alan kaydetsin diye çizilir.
 */
function SliderTest({ index, total, busy, askDevice = false, onComplete }) {
  return (
    <MouseTestFrame task="MOUSE_SLIDER" title="Kaydırıcı" index={index} total={total} busy={busy}
      askDevice={askDevice} onComplete={onComplete}
      instructions={(
        <>
          <p>
            Her denemede bir <strong>hedef değer</strong> göreceksiniz. Yuvarlak tutamacı fareyle tutup sürükleyin,
            hedef değere getirip bırakın, sonra <strong>Tamam</strong>a basın.
          </p>
          <ul>
            <li>{SLIDER_TARGETS.length} deneme var. Bıraktıktan sonra isterseniz yeniden tutup düzeltebilirsiniz.</li>
            <li>Tam tutturamazsanız sorun değil; her zamanki gibi kullanın.</li>
          </ul>
        </>
      )}>
      {(ctx) => <SliderBoard {...ctx} />}
    </MouseTestFrame>
  );
}

function SliderBoard({ recorder, device, onDone }) {
  const [trial, setTrial] = useState(0);
  const [value, setValue] = useState(SLIDER.min);
  const [dragging, setDragging] = useState(false);
  const [released, setReleased] = useState(false); // bu denemede en az bir kez bırakıldı: "Tamam" açık
  const drag = useRef(null); // { offset }: tutamacın neresinden tutuldu
  const done = trial >= SLIDER_TARGETS.length;
  const target = SLIDER_TARGETS[Math.min(trial, SLIDER_TARGETS.length - 1)];

  useEffect(() => recorder.once(MouseEventType.SLIDER_TARGET, `0:${SLIDER_TARGETS[0]}`), [recorder]);

  function handleDown(point) {
    if (done) return;
    if (inConfirm(point)) {
      if (released) confirm();
      return;
    }
    const thumb = { x: sliderX(value), y: SLIDER.y };
    if (distance(point, thumb) > SLIDER.thumb / 2 + 6) return;
    drag.current = { offset: point.x - thumb.x };
    setDragging(true);
    recorder.add(MouseEventType.SLIDER_GRAB, trial);
  }

  function handleMove(point) {
    if (drag.current) setValue(sliderValue(point.x - drag.current.offset));
  }

  function handleUp(point) {
    if (!drag.current) return;
    const at = sliderValue(point.x - drag.current.offset);
    drag.current = null;
    setDragging(false);
    setValue(at);
    setReleased(true);
    recorder.add(MouseEventType.SLIDER_RELEASE, `${trial}:${at}:${target}`);
  }

  // "Tamam": deneme biter, sıradaki tutamaç 0'dan başlar
  function confirm() {
    recorder.add(MouseEventType.SLIDER_CONFIRM, `${trial}:${value}:${target}`);
    const next = trial + 1;
    setTrial(next);
    setReleased(false);
    if (next < SLIDER_TARGETS.length) {
      setValue(SLIDER.min);
      recorder.add(MouseEventType.SLIDER_TARGET, `${next}:${SLIDER_TARGETS[next]}`);
    } else {
      onDone();
    }
  }

  const thumbX = sliderX(value);
  return (
    <div className="mouse-test">
      <p className="mouse-status" aria-live="polite">
        {done ? 'Tamamlandı. “Devam” ile geçebilirsiniz.' : `Deneme ${trial + 1}/${SLIDER_TARGETS.length}`}
      </p>
      <MouseArena recorder={recorder} size={SLIDER_ARENA} device={device} label="Kaydırıcı alanı"
        onDown={handleDown} onMove={handleMove} onUp={handleUp}>
        {!done && <p className="slider-target" data-testid="slider-target">Hedef değer: <strong>{target}</strong></p>}
        <div className="slider-track" style={{ left: SLIDER.trackLeft, width: SLIDER.trackRight - SLIDER.trackLeft, top: SLIDER.y - 3 }} />
        <span className="slider-end" style={{ left: SLIDER.trackLeft - 40, top: SLIDER.y - 10 }}>{SLIDER.min}</span>
        <span className="slider-end" style={{ left: SLIDER.trackRight + 16, top: SLIDER.y - 10 }}>{SLIDER.max}</span>
        <span className="slider-value" data-testid="slider-value" style={{ left: thumbX - 30, top: SLIDER.y - 52 }}>{value}</span>
        <div className="slider-thumb" data-testid="slider-thumb" data-dragging={dragging || undefined}
          role="slider" aria-label="Değer" aria-valuemin={SLIDER.min} aria-valuemax={SLIDER.max} aria-valuenow={value}
          style={{ left: thumbX - SLIDER.thumb / 2, top: SLIDER.y - SLIDER.thumb / 2, width: SLIDER.thumb, height: SLIDER.thumb }} />
        {!done && (
          <div className="slider-confirm" data-testid="slider-confirm" role="button" aria-disabled={!released}
            style={{ left: SLIDER.confirm.x, top: SLIDER.confirm.y, width: SLIDER.confirm.width, height: SLIDER.confirm.height }}>
            Tamam
          </div>
        )}
      </MouseArena>
    </div>
  );
}

export default SliderTest;
