// Küçük çizgi simgeler (24×24, currentColor). Hepsi süs: aria-hidden; anlamı yanındaki metin taşır.
function Icon({ size = 20, children, strokeWidth = 1.8 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth={strokeWidth} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      {children}
    </svg>
  );
}

export const CheckIcon = (props) => <Icon {...props}><path d="m5 12.5 4.2 4.2L19 7" /></Icon>;
export const AlertIcon = (props) => (
  <Icon {...props}><path d="M12 8.5v4.5M12 16.5h.01" /><path d="M10.3 3.9 2.6 17.3A2 2 0 0 0 4.3 20.3h15.4a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z" /></Icon>
);
export const CrossIcon = (props) => <Icon {...props}><path d="M7 7l10 10M17 7 7 17" /></Icon>;
export const ShieldIcon = (props) => (
  <Icon {...props}><path d="M12 3 4.5 6v5.5c0 4.4 3.1 8.1 7.5 9.5 4.4-1.4 7.5-5.1 7.5-9.5V6L12 3Z" /><path d="m8.8 12.2 2.2 2.2 4.3-4.4" /></Icon>
);
export const ListIcon = (props) => (
  <Icon {...props}><path d="M9 6h11M9 12h11M9 18h11" /><path d="M4.5 6h.01M4.5 12h.01M4.5 18h.01" /></Icon>
);
export const DotIcon = (props) => <Icon {...props}><circle cx="12" cy="12" r="3.5" /></Icon>;
export const KeyboardIcon = (props) => (
  <Icon {...props}><rect x="2.5" y="6" width="19" height="12" rx="2" /><path d="M6 10h.01M9 10h.01M12 10h.01M15 10h.01M18 10h.01M8 14h8" /></Icon>
);
