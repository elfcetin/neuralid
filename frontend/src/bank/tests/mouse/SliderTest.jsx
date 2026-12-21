import { useEffect, useRef, useState } from 'react';
import { useText } from '../../../i18n/language';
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
const TEXT = {
  tr: {
    title: 'Kaydırıcı',
    intro: <>Her denemede bir <strong>hedef değer</strong> göreceksiniz. Yuvarlak tutamacı fareyle tutup sürükleyin, hedef değere getirip bırakın, sonra <strong>Tamam</strong>a basın.</>,
    rules: (n) => [`${n} deneme var. Bıraktıktan sonra isterseniz yeniden tutup düzeltebilirsiniz.`, 'Tam tutturamazsanız sorun değil; her zamanki gibi kullanın.'],
    done: 'Tamamlandı. “Devam” ile geçebilirsiniz.',
    progress: (i, n) => `Deneme ${i}/${n}`,
    area: 'Kaydırıcı alanı',
    target: 'Hedef değer:',
    value: 'Değer',
    ok: 'Tamam',
  },
  en: {
    title: 'Slider',
    intro: <>In each trial you will see a <strong>target value</strong>. Grab the round handle with the mouse, drag it to the target value and release, then press <strong>OK</strong>.</>,
    rules: (n) => [`There are ${n} trials. After releasing, you can grab the handle again to adjust it.`, 'If you can’t hit it exactly, that’s fine; use it as you normally would.'],
    done: 'Done. You can move on with “Continue”.',
    progress: (i, n) => `Trial ${i}/${n}`,
    area: 'Slider area',
    target: 'Target value:',
    value: 'Value',
    ok: 'OK',
  },
};

function SliderTest({ index, total, busy, askDevice = false, onComplete }) {
  const t = useText(TEXT);
  return (
    <MouseTestFrame task="MOUSE_SLIDER" title={t.title} index={index} total={total} busy={busy}
      askDevice={askDevice} onComplete={onComplete}
      instructions={(
        <>
          <p>{t.intro}</p>
          <ul>{t.rules(SLIDER_TARGETS.length).map((rule) => <li key={rule}>{rule}</li>)}</ul>
        </>
      )}>
      {(ctx) => <SliderBoard {...ctx} t={t} />}
    </MouseTestFrame>
  );
}

function SliderBoard({ recorder, device, onDone, t }) {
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
        {done ? t.done : t.progress(trial + 1, SLIDER_TARGETS.length)}
      </p>
      <MouseArena recorder={recorder} size={SLIDER_ARENA} device={device} label={t.area}
        onDown={handleDown} onMove={handleMove} onUp={handleUp}>
        {!done && <p className="slider-target" data-testid="slider-target">{t.target} <strong>{target}</strong></p>}
        <div className="slider-track" style={{ left: SLIDER.trackLeft, width: SLIDER.trackRight - SLIDER.trackLeft, top: SLIDER.y - 3 }} />
        <span className="slider-end" style={{ left: SLIDER.trackLeft - 40, top: SLIDER.y - 10 }}>{SLIDER.min}</span>
        <span className="slider-end" style={{ left: SLIDER.trackRight + 16, top: SLIDER.y - 10 }}>{SLIDER.max}</span>
        <span className="slider-value" data-testid="slider-value" style={{ left: thumbX - 30, top: SLIDER.y - 52 }}>{value}</span>
        <div className="slider-thumb" data-testid="slider-thumb" data-dragging={dragging || undefined}
          role="slider" aria-label={t.value} aria-valuemin={SLIDER.min} aria-valuemax={SLIDER.max} aria-valuenow={value}
          style={{ left: thumbX - SLIDER.thumb / 2, top: SLIDER.y - SLIDER.thumb / 2, width: SLIDER.thumb, height: SLIDER.thumb }} />
        {!done && (
          <div className="slider-confirm" data-testid="slider-confirm" role="button" aria-disabled={!released}
            style={{ left: SLIDER.confirm.x, top: SLIDER.confirm.y, width: SLIDER.confirm.width, height: SLIDER.confirm.height }}>
            {t.ok}
          </div>
        )}
      </MouseArena>
    </div>
  );
}

export default SliderTest;
