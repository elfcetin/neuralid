// Basılan tuşun kendisini değil, kategorisini döndürür.
// Amaç: yazılan metni sunucuya göndermeden ritim/dinamik analizi yapabilmek.
export const KeyCategory = Object.freeze({
  LETTER: 'LETTER',
  DIGIT: 'DIGIT',
  SPACE: 'SPACE',
  PUNCTUATION: 'PUNCTUATION',
  DELETION: 'DELETION',
  ENTER: 'ENTER',
  MODIFIER: 'MODIFIER',
  NAVIGATION: 'NAVIGATION',
  OTHER: 'OTHER',
});

const MODIFIER_KEYS = new Set(['Shift', 'Control', 'Alt', 'Meta', 'CapsLock', 'AltGraph']);
const NAVIGATION_KEYS = new Set([
  'ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown',
  'Home', 'End', 'PageUp', 'PageDown', 'Tab',
]);

// key: KeyboardEvent.key değeri (ör. 'a', 'Ş', '7', 'Backspace')
export function keyCategory(key) {
  if (typeof key !== 'string' || key.length === 0) return KeyCategory.OTHER;

  if (key === 'Backspace' || key === 'Delete') return KeyCategory.DELETION;
  if (key === 'Enter') return KeyCategory.ENTER;
  if (key === ' ') return KeyCategory.SPACE;
  if (MODIFIER_KEYS.has(key)) return KeyCategory.MODIFIER;
  if (NAVIGATION_KEYS.has(key)) return KeyCategory.NAVIGATION;

  // Tek karakterlik (yazdırılabilir) tuşlar
  if ([...key].length === 1) {
    if (/\p{L}/u.test(key)) return KeyCategory.LETTER; // Türkçe harfler dahil
    if (/\p{Nd}/u.test(key)) return KeyCategory.DIGIT;
    if (/[\p{P}\p{S}]/u.test(key)) return KeyCategory.PUNCTUATION;
  }

  return KeyCategory.OTHER;
}
