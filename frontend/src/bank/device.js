// Çalışma klavye ve fare/trackpad ister (Türkçe Q klavye, fare testleri). Telefon ve tablette ekran klavyesi ve
// dokunma, ölçülen davranışı tamamen değiştirir; bu cihazlarda test başlatılmaz.
// Masaüstü sayılır: hassas bir işaretçi var (fare/trackpad) ve pencere en az MIN_WIDTH piksel.
// matchMedia yoksa (eski tarayıcı, test ortamı) engellenmez.
export const MIN_WIDTH = 640;

export function isDesktopCapable(win = globalThis.window) {
  if (!win || typeof win.matchMedia !== 'function') return true;
  const finePointer = win.matchMedia('(any-pointer: fine)').matches;
  return finePointer && (win.innerWidth ?? MIN_WIDTH) >= MIN_WIDTH;
}
