import { useId } from 'react';

// NeuralID simgesi: iki düğümü (nöron) birleştiren bir sinyal dalgası. Soyut, özgün bir çizim;
// renkler temadan (--nid-primary → --nid-accent zemin, üstünde --nid-on-primary çizgi).
function BrandMark({ size = 28, className = 'brand-mark' }) {
  const gradient = `nid-mark-${useId().replace(/:/g, '')}`;
  return (
    <svg className={className} width={size} height={size} viewBox="0 0 28 28" aria-hidden="true" focusable="false">
      <defs>
        <linearGradient id={gradient} x1="0" y1="0" x2="28" y2="28" gradientUnits="userSpaceOnUse">
          <stop offset="0" style={{ stopColor: 'var(--nid-primary)' }} />
          <stop offset="1" style={{ stopColor: 'var(--nid-accent)' }} />
        </linearGradient>
      </defs>
      <rect width="28" height="28" rx="8" fill={`url(#${gradient})`} />
      <path
        d="M6 15.5h2.6l2.2-5.6 3.3 9.6 2.6-7.1 1.6 3.1H22"
        fill="none"
        style={{ stroke: 'var(--nid-on-primary)' }}
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="6" cy="15.5" r="1.7" style={{ fill: 'var(--nid-on-primary)' }} />
      <circle cx="22" cy="15.5" r="1.7" style={{ fill: 'var(--nid-on-primary)' }} />
    </svg>
  );
}

export default BrandMark;
