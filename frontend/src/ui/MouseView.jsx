import { useRef, useState } from 'react';
import { EventType } from '../logging/EventType';
import { createEvent } from '../logging/InteractionEvent';

// MOUSE_MOVE en fazla bu sıklıkta (ms): hedefi aşma tespiti için 100 ms kaba kalıyor
const MOVE_THROTTLE_MS = 16;
// Slider tutamacı rayın bu yüzdesini geçince doğrulanmış sayılır
const SLIDER_DONE_PERCENT = 95;
const ARENA_ID = 'mouse-arena';
// index.css .slider-thumb genişliği: tutamaç rayın içinde kalsın diye konumdan düşülür
const THUMB_PX = 48;

function parseContent(content) {
  try {
    const parsed = JSON.parse(content);
    if (Array.isArray(parsed?.targets) && parsed.targets.length > 0) {
      return { radius: Number(parsed.radius) || 5, targets: parsed.targets };
    }
  } catch {
    // aşağıda null
  }
  return null;
}

// Elemana göre yüzde koordinat, 1 ondalık: "37.5,62.1"
function percentPoint(e, element) {
  const rect = element.getBoundingClientRect();
  const x = ((e.clientX - rect.left) / rect.width) * 100;
  const y = ((e.clientY - rect.top) / rect.height) * 100;
  return { x: Math.round(x * 10) / 10, y: Math.round(y * 10) / 10 };
}

const format = (p) => `${p.x},${p.y}`;
const clamp = (v) => Math.min(100, Math.max(0, v));

/**
 * Fare testi: (a) kare alanda sırayla hedef daireler; her doğru tıklamada sonraki görünür.
 * (b) Ardından "kaydırarak doğrula" slider'ı. Bitince onComplete çağrılır (cevap "DONE").
 *
 * Kayıt (backend MouseFeatureExtractor ile uyumlu):
 *  - Hedef aşaması MOUSE_MOVE = alana göre yüzde ("x,y"); alan kare, x ve y aynı ölçekte.
 *  - Her tıklamadan hemen önce tıklama noktası bir MOUSE_MOVE olarak (kısıtlamasız) yazılır.
 *  - MOUSE_CLICK = görünen hedefin id'si; ıskalama "mouse-arena".
 *  - Slider: MOUSE_DOWN / MOUSE_UP ve sürükleme sırasındaki MOUSE_MOVE = raya göre yüzde.
 */
function MouseView({ content, notify, onComplete, submitting, submitError }) {
  const layout = parseContent(content);
  const [index, setIndex] = useState(0);
  const [sliderPos, setSliderPos] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [done, setDone] = useState(false);
  const arenaRef = useRef(null);
  const trackRef = useRef(null);
  const lastMoveRef = useRef(0);

  if (!layout) {
    return <p className="status status-error" role="alert">Fare testi yüklenemedi.</p>;
  }

  const { radius, targets } = layout;
  const onTargets = index < targets.length;
  const current = onTargets ? targets[index] : null;

  function logMove(point, force = false) {
    const now = performance.now();
    if (!force && now - lastMoveRef.current < MOVE_THROTTLE_MS) return;
    lastMoveRef.current = now;
    notify(createEvent(EventType.MOUSE_MOVE, format(point)));
  }

  function handleArenaMove(e) {
    logMove(percentPoint(e, arenaRef.current));
  }

  function handleArenaClick(e) {
    if (!current) return;
    // Tıklama noktası: isabet (hedef merkezine uzaklık) bundan hesaplanır
    logMove(percentPoint(e, arenaRef.current), true);
    const hit = e.target.id === current.id;
    notify(createEvent(EventType.MOUSE_CLICK, hit ? current.id : ARENA_ID));
    if (hit) setIndex((i) => i + 1);
  }

  function sliderPoint(e) {
    const p = percentPoint(e, trackRef.current);
    return { x: clamp(p.x), y: clamp(p.y) };
  }

  function handlePointerDown(e) {
    if (done) return;
    e.currentTarget.setPointerCapture?.(e.pointerId);
    setDragging(true);
    notify(createEvent(EventType.MOUSE_DOWN, format(sliderPoint(e))));
  }

  function handlePointerMove(e) {
    if (!dragging) return;
    const p = sliderPoint(e);
    setSliderPos(p.x);
    logMove(p);
  }

  function handlePointerUp(e) {
    if (!dragging) return;
    setDragging(false);
    const p = sliderPoint(e);
    notify(createEvent(EventType.MOUSE_UP, format(p)));
    if (p.x >= SLIDER_DONE_PERCENT) {
      setSliderPos(100);
      setDone(true);
      onComplete();
    } else {
      setSliderPos(0); // yarım kaldı: başa dön, yeniden denenebilir
    }
  }

  if (onTargets) {
    return (
      <div className="mouse-task">
        <p className="puzzle-instruction">
          Beliren daireye tıklayın ({index + 1} / {targets.length}).
        </p>
        <div
          id={ARENA_ID}
          ref={arenaRef}
          className="mouse-arena"
          onMouseMove={handleArenaMove}
          onClick={handleArenaClick}
        >
          <button
            key={current.id}
            id={current.id}
            type="button"
            className="mouse-target"
            style={{ left: `${current.x}%`, top: `${current.y}%`, width: `${radius * 2}%` }}
            aria-label={`Hedef ${index + 1}`}
          />
        </div>
      </div>
    );
  }

  return (
    <div className="mouse-task">
      <p className="puzzle-instruction">Doğrulamak için tutamacı sağa sonuna kadar kaydırın.</p>
      <div
        ref={trackRef}
        className={`slider-track${done ? ' slider-track-done' : ''}`}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerUp}
      >
        <span className="slider-label" aria-hidden="true">
          {done ? 'Doğrulandı' : 'Kaydırarak doğrula →'}
        </span>
        <div
          id="slider-thumb"
          className="slider-thumb"
          style={{
            left: `calc(${sliderPos}% - ${(sliderPos / 100) * THUMB_PX}px)`,
            transition: dragging ? 'none' : undefined,
          }}
          onPointerDown={handlePointerDown}
          role="slider"
          aria-label="Kaydırarak doğrula"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round(sliderPos)}
        />
      </div>
      {submitting && <p className="status" role="status">Gönderiliyor...</p>}
      {submitError && (
        <>
          <p className="status status-error form-error" role="alert">{submitError}</p>
          <button type="button" className="btn-primary" onClick={onComplete}>Tekrar dene</button>
        </>
      )}
    </div>
  );
}

export default MouseView;
