// Hero illüstrasyonu: soyut bir yazma ritmi dalgası, tuş aralığı çubukları ve fare yörüngesi.
// Fotoğraf, stok görsel ya da başka bir marka yok. Çizim animasyonu kısa ve yalnızca bir kez;
// prefers-reduced-motion'da hiç yok (site.css).
const BARS = [34, 22, 46, 18, 30, 52, 26, 20, 40, 28, 44, 24, 36];

function HeroArt() {
  return (
    <svg className="hero-art" viewBox="0 0 440 340" role="img" aria-label="Yazma ritmi ve fare yörüngesini anlatan soyut çizim">
      <defs>
        <linearGradient id="hero-wave" x1="0" x2="1" y1="0" y2="0">
          <stop offset="0" className="hero-stop-primary" />
          <stop offset="1" className="hero-stop-accent" />
        </linearGradient>
      </defs>
      <rect x="8" y="8" width="424" height="324" rx="28" className="hero-art-card" />

      {/* Tuş aralıkları: her çubuk iki tuş arasındaki süre */}
      <g className="hero-art-bars">
        {BARS.map((h, i) => (
          <rect key={i} x={48 + i * 27} y={290 - h} width="13" height={h} rx="5" />
        ))}
      </g>
      <line x1="40" x2="400" y1="294" y2="294" className="hero-art-baseline" />

      {/* Yazma ritmi dalgası */}
      <path className="hero-art-wave" stroke="url(#hero-wave)"
        d="M40 168 C70 120 92 120 112 160 S150 214 176 168 S214 96 244 148 S290 206 316 150 S362 108 400 142" />
      <path className="hero-art-wave-soft"
        d="M40 188 C72 152 96 154 116 182 S152 226 180 190 S218 132 248 172 S292 222 318 176 S364 140 400 166" />

      {/* Fare yörüngesi: tıklama noktaları arası eğri */}
      <path className="hero-art-trail" d="M76 92 C120 40 196 56 214 84 S288 120 336 66" />
      <circle cx="76" cy="92" r="6" className="hero-art-node" />
      <circle cx="214" cy="84" r="6" className="hero-art-node" />
      <circle cx="336" cy="66" r="9" className="hero-art-node hero-art-node-end" />
      <circle cx="336" cy="66" r="16" className="hero-art-ring" />
    </svg>
  );
}

export default HeroArt;
