import { PROJECT } from './site/content';

// Çalışmanın katılımcıya söylenen koşulları: tanıtım sitesi, karşılama, onam ve bitiş aynı metni kullanır.
// enrollSessions backend'deki neuralid.verification.enroll-sessions ile aynı olmalı (profil bu kadar
// oturumdan çıkarılır). Süre docs/PLAN.md "Oturum süresi"nden (V13, ~6–7 dk).
const team = PROJECT.team.join(', ');

const TEXTS = Object.freeze({
  // Saklama: ekip kararı (21 Ara 2026)
  tr: {
    retention: 'Veriler proje süresince saklanır. Proje bittiğinde katılımcı kodları rastgele numaralarla '
      + 'değiştirilir; veri yalnızca anonim olarak akademik amaçla tutulur.',
    access: 'Verilere yalnızca proje ekibi erişir. Veriler Avrupa’daki (Frankfurt) sunucularda saklanır.',
    rights: `Verilerinizin silinmesini istiyorsanız katılımcı kodunuzla proje ekibinden birine ulaşın `
      + `(${team}); kodunuza ait bütün oturumlar silinir.`,
  },
  en: {
    retention: 'Data is kept for the duration of the project. When the project ends, participant codes are '
      + 'replaced with random numbers and the data is kept only in anonymous form for academic use.',
    access: 'Only the project team can access the data. It is stored on servers in Europe (Frankfurt).',
    rights: `To have your data deleted, contact a member of the project team (${team}) with your participant `
      + 'code; all sessions under your code will be deleted.',
  },
});

export const STUDY = Object.freeze({
  enrollSessions: 5,
  sessionMinutes: 7,
  ...TEXTS.tr,
});

// Arayüz dilinde: sayılar ve metinler
export function study(lang = 'tr') {
  return { ...STUDY, ...(TEXTS[lang] ?? TEXTS.tr) };
}
