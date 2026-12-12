// Talimat kartlarının içeriği: her oturumda aynı, böylece oturumlar karşılaştırılabilir.
// Değerler kurgusal. Açıklama metni burada değil: sunucudan gelir (GET /bank/instructions), çünkü
// özellikler de aynı metinden çıkarılır.
import { MARKET_DESCRIPTION } from './fakeAccount.js';

export const DASHBOARD_STEPS = Object.freeze([
  'Hesap bakiyenize bakın.',
  `Son işlemlerde "${MARKET_DESCRIPTION}" satırını bulun.`,
  'Menüden "Para Gönder"i seçin.',
]);

export const TRANSFER_INSTRUCTION = Object.freeze({
  recipient: 'Deniz Arslan',
  // Kontrol hanesi 00: geçerli bir IBAN olamaz, gerçek bir hesaba denk gelmez
  iban: 'TR00 0000 1234 5678 9012 3456 78',
  amount: '250,00',
});
