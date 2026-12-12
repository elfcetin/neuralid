// Transfer formunun doğrulaması. Form içeriği tarayıcıda kalır, sunucuya gitmez (docs/API.md);
// burada yalnızca biçim kontrol edilir, talimat kartıyla birebir eşleşme aranmaz.

export function normalizeIban(raw) {
  return String(raw ?? '').replace(/\s+/g, '').toUpperCase();
}

// Yalnızca biçim: TR + 24 rakam. Kontrol hanesi doğrulanmaz (talimat kartındaki kurgusal
// IBAN bilerek geçersiz kontrol hanesi taşır).
export function isValidIbanFormat(raw) {
  return /^TR\d{24}$/.test(normalizeIban(raw));
}

// Türkçe tutar: "250", "250,5", "250,50", "1.250,00". Geçersizse null.
export function parseAmount(raw) {
  const text = String(raw ?? '').trim();
  if (!/^(\d{1,3}(\.\d{3})+|\d+)(,\d{1,2})?$/.test(text)) return null;
  const value = Number(text.replace(/\./g, '').replace(',', '.'));
  return Number.isFinite(value) ? value : null;
}

export const MAX_AMOUNT = 1_000_000;

// Alan → hata mesajı; geçerliyse boş nesne
export function validateTransfer({ recipient, iban, amount, description }) {
  const errors = {};
  if (!String(recipient ?? '').trim()) errors.recipient = 'Alıcının adını yazın.';
  if (!isValidIbanFormat(iban)) errors.iban = 'IBAN, TR ve ardından 24 rakamdan oluşmalı.';
  const value = parseAmount(amount);
  if (value === null) errors.amount = 'Tutarı 250,00 biçiminde yazın.';
  else if (value <= 0) errors.amount = 'Tutar sıfırdan büyük olmalı.';
  else if (value > MAX_AMOUNT) errors.amount = 'Tutar çok yüksek.';
  if (!String(description ?? '').trim()) errors.description = 'Açıklamayı yazın.';
  return errors;
}
