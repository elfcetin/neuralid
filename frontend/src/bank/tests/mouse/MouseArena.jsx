import { useEffect, useRef } from 'react';
import { MouseEventType, deviceInfo, formatPoint, normalize, samplesOf } from './recorder';

/**
 * Fare testlerinin sabit boyutlu alanı. Pointer Events ile kaydeder: pointermove'da tarayıcının birleştirdiği
 * tüm örnekler (getCoalescedEvents), birincil düğmeyle basma ve bırakma. Basılıyken işaretçi yakalanır
 * (setPointerCapture): alanın dışına taşan sürükleme de kaydedilir. Kayıt alana göre 0–1 normalize; testlere
 * geri çağrılarla alan pikseli verilir.
 *
 * Bağlandığı anda MOUSE_DEVICE yazılır. Animasyon ya da gecikme yok; touch-action: none (sürükleme sayfayı
 * kaydırmaz).
 */
// İşaretçi yakalama desteklenmiyorsa ya da işaretçi geçersizse (ör. bırakılmış) kayıt yine sürer
function capture(action) {
  try {
    action();
  } catch {
    // yok sayılır
  }
}

function MouseArena({ recorder, size, device, label, onDown, onMove, onUp, children }) {
  const ref = useRef(null);

  useEffect(() => {
    recorder.once(MouseEventType.DEVICE, deviceInfo(device, size, ref.current.getBoundingClientRect()));
    // yalnızca bağlanınca: cihaz seçimi test sırasında değişmez
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [recorder]);

  function toArena(sample) {
    const p = normalize(sample.clientX, sample.clientY, ref.current.getBoundingClientRect(), size);
    return { norm: p, px: { x: p.x * size.width, y: p.y * size.height } };
  }

  function handleDown(e) {
    if (e.button !== 0) return;
    recorder.pointer(e.pointerType, e.timeStamp);
    capture(() => ref.current.setPointerCapture?.(e.pointerId));
    const p = toArena(e);
    recorder.add(MouseEventType.DOWN, formatPoint(p.norm), e.timeStamp);
    onDown?.(p.px);
  }

  function handleMove(e) {
    recorder.pointer(e.pointerType, e.timeStamp);
    for (const sample of samplesOf(e.nativeEvent)) {
      const p = toArena(sample);
      recorder.add(MouseEventType.MOVE, formatPoint(p.norm), sample.timeStamp);
      onMove?.(p.px, e.buttons);
    }
  }

  function handleUp(e) {
    if (e.button !== 0 && e.type !== 'pointercancel') return;
    capture(() => ref.current.hasPointerCapture?.(e.pointerId) && ref.current.releasePointerCapture(e.pointerId));
    const p = toArena(e);
    recorder.add(MouseEventType.UP, formatPoint(p.norm), e.timeStamp);
    onUp?.(p.px);
  }

  return (
    <div ref={ref} className="mouse-arena" role="application" aria-label={label}
      style={{ width: size.width, height: size.height }}
      onPointerDown={handleDown} onPointerMove={handleMove} onPointerUp={handleUp} onPointerCancel={handleUp}
      onContextMenu={(e) => e.preventDefault()} onDragStart={(e) => e.preventDefault()}>
      {children}
    </div>
  );
}

export default MouseArena;
