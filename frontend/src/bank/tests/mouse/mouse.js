// Fare testlerinin sabitleri ve saf geometrisi (DOM'suz test edilir).
//
// Düzen herkes için AYNIDIR: hedefler, slider değerleri ve çizgi yolu burada sabit listedir. Listeler bir kez
// sabit tohumla (mulberry32, tohum 20261220) üretilip buraya yazıldı; backend MouseLayout aynı listeyi kullanır (MouseLayoutTest denetler).
// Koordinatlar test alanının piksel cinsinden (sol üst köşe 0,0); kayıtta alana göre 0–1 normalize edilir.

// Hedef tıklama ve çizgi takibi alanı (CSS piksel). Pencere bundan darsa test açılmaz, uyarı gösterilir.
export const ARENA = Object.freeze({ width: 800, height: 500 });
// Slider alanı: aynı genişlik, daha alçak
export const SLIDER_ARENA = Object.freeze({ width: 800, height: 240 });
// Alanın sığması için pencerenin en küçük boyutu (alan + çerçeve kenar boşlukları)
export const MIN_WINDOW = Object.freeze({ width: 900, height: 620 });

/**
 * Hedef tıklama (MOUSE_TARGET): 15 daire, sırayla; her biri bir öncekine basılınca belirir. İlki alanın
 * ortasındaki başlangıç hedefidir. d: çap (px). Ardışık hedefler arası uzaklık 140/200/260/320/380 px, çap
 * 24–72 px: Fitts zorluk indeksi log2(D/W + 1) ≈ 1,6–4,1 bit arası değişir.
 */
export const TARGETS = Object.freeze([
  { x: 400, y: 250, d: 48 }, { x: 536, y: 217, d: 24 }, { x: 344, y: 162, d: 30 }, { x: 105, y: 458, d: 52 },
  { x: 459, y: 320, d: 72 }, { x: 200, y: 342, d: 52 }, { x: 534, y: 161, d: 24 }, { x: 673, y: 149, d: 72 },
  { x: 539, y: 190, d: 52 }, { x: 736, y: 442, d: 44 }, { x: 547, y: 264, d: 24 }, { x: 197, y: 116, d: 36 },
  { x: 393, y: 287, d: 36 }, { x: 619, y: 415, d: 72 }, { x: 757, y: 391, d: 36 },
].map(Object.freeze));

// Slider (MOUSE_SLIDER): 5 deneme; her denemede tutamaç 0'dan başlar, hedef değere sürüklenip bırakılır.
// Bıraktıktan sonra yeniden tutup düzeltilebilir; denemeyi alanın içindeki "Tamam" bitirir (confirm: sol üst
// köşe ve boyut, alan pikseli).
export const SLIDER_TARGETS = Object.freeze([79, 39, 60, 27, 75]);
export const SLIDER = Object.freeze({
  min: 0, max: 100, trackLeft: 100, trackRight: 700, y: 140, thumb: 28,
  confirm: Object.freeze({ x: 620, y: 184, width: 140, height: 40 }),
});

export function inConfirm(point) {
  const { x, y, width, height } = SLIDER.confirm;
  return point.x >= x && point.x <= x + width && point.y >= y && point.y <= y + height;
}

// Çizgi takibi (MOUSE_TRACE): yol bu kontrol noktalarından geçen Catmull-Rom eğrisidir
export const TRACE_CONTROL = Object.freeze([
  [70, 400], [180, 130], [320, 360], [450, 120], [590, 370], [730, 110],
].map(Object.freeze));
export const TRACE = Object.freeze({
  band: 36,          // çizilen yolun kalınlığı (px)
  startRadius: 26,   // başlangıç/bitiş dairesi
  onPath: 30,        // bu uzaklık içinde ilerleme sayılır
  offPath: 45,       // bunu aşınca nazik uyarı (test sürer)
  lookAhead: 12,     // kestirmeyi önler: ilerleme en çok bu kadar örnek ileri atlayabilir
  samplesPerSegment: 40,
});

// Fitts zorluk indeksi (Shannon biçimi), bit
export function fittsId(distance, width) {
  return Math.log2(distance / width + 1);
}

export function distance(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y);
}

export function isHit(point, target) {
  return distance(point, target) <= target.d / 2;
}

// Slider: alandaki x → değer (tam sayı, uçlarda sınırlı); değer → tutamacın x'i
export function sliderValue(x) {
  const { min, max, trackLeft, trackRight } = SLIDER;
  const ratio = Math.min(1, Math.max(0, (x - trackLeft) / (trackRight - trackLeft)));
  return Math.round(min + ratio * (max - min));
}

export function sliderX(value) {
  const { min, max, trackLeft, trackRight } = SLIDER;
  return trackLeft + ((value - min) / (max - min)) * (trackRight - trackLeft);
}

// Catmull-Rom (uniform) ile kontrol noktalarından geçen yol; yalnızca toplama ve çarpma (her tarayıcıda aynı)
export function tracePath(control = TRACE_CONTROL, perSegment = TRACE.samplesPerSegment) {
  const pts = control.map(([x, y]) => ({ x, y }));
  const at = (i) => pts[Math.max(0, Math.min(pts.length - 1, i))];
  const out = [];
  for (let i = 0; i < pts.length - 1; i++) {
    const [p0, p1, p2, p3] = [at(i - 1), at(i), at(i + 1), at(i + 2)];
    for (let s = 0; s < perSegment; s++) {
      const t = s / perSegment;
      const t2 = t * t;
      const t3 = t2 * t;
      const f = (a, b, c, d) => 0.5 * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3);
      out.push({ x: f(p0.x, p1.x, p2.x, p3.x), y: f(p0.y, p1.y, p2.y, p3.y) });
    }
  }
  out.push({ ...pts.at(-1) });
  return out;
}

export const TRACE_PATH = Object.freeze(tracePath().map(Object.freeze));

// Noktanın yola uzaklığı (doğru parçalarına en kısa uzaklık) ve en yakın örneğin sırası. from/to: aranacak aralık.
export function nearestOnPath(point, path = TRACE_PATH, from = 0, to = path.length - 1) {
  let best = { index: from, distance: Infinity };
  for (let i = Math.max(0, from); i <= Math.min(path.length - 1, to); i++) {
    const d = distance(point, path[i]);
    if (d < best.distance) best = { index: i, distance: d };
  }
  return best;
}

export function distanceToPath(point, path = TRACE_PATH) {
  let best = Infinity;
  for (let i = 0; i < path.length - 1; i++) {
    const a = path[i];
    const b = path[i + 1];
    const dx = b.x - a.x;
    const dy = b.y - a.y;
    const len2 = dx * dx + dy * dy;
    const t = len2 === 0 ? 0 : Math.max(0, Math.min(1, ((point.x - a.x) * dx + (point.y - a.y) * dy) / len2));
    best = Math.min(best, Math.hypot(point.x - (a.x + t * dx), point.y - (a.y + t * dy)));
  }
  return best;
}

/**
 * Çizgi takibinde bir örneğin ilerlemeye etkisi. progress: şimdiye kadar ulaşılan en ileri örnek sırası.
 * Yalnızca yola yakınsa (onPath) ve en çok lookAhead örnek ileride ise ilerler: kestirme sayılmaz.
 * @returns {{ progress: number, off: boolean, distance: number }}
 */
export function traceStep(point, progress, path = TRACE_PATH) {
  const d = distanceToPath(point, path);
  const near = nearestOnPath(point, path, progress, progress + TRACE.lookAhead);
  const next = d <= TRACE.onPath && near.distance <= TRACE.onPath ? Math.max(progress, near.index) : progress;
  return { progress: next, off: d > TRACE.offPath, distance: d };
}

export function traceDone(progress, path = TRACE_PATH) {
  return progress >= path.length - 2;
}
