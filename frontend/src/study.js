import { PROJECT } from './site/content';

// Çalışmanın katılımcıya söylenen koşulları: tanıtım sitesi, karşılama, onam ve bitiş aynı metni kullanır.
// ENROLL_SESSIONS backend'deki neuralid.verification.enroll-sessions ile aynı olmalı (profil bu kadar
// oturumdan çıkarılır). Süre docs/PLAN.md "Oturum süresi"nden (V13, ~6–7 dk).
export const STUDY = Object.freeze({
  enrollSessions: 5,
  sessionMinutes: 7,
  // Saklama: ekip kararı (21 Ara 2026)
  retention: 'Veriler proje süresince saklanır. Proje bittiğinde katılımcı kodları rastgele numaralarla '
    + 'değiştirilir; veri yalnızca anonim olarak akademik amaçla tutulur.',
  access: 'Verilere yalnızca proje ekibi erişir. Veriler Avrupa’daki (Frankfurt) sunucularda saklanır.',
  rights: `Verilerinizin silinmesini istiyorsanız katılımcı kodunuzla proje ekibinden birine ulaşın `
    + `(${PROJECT.team.join(', ')}); kodunuza ait bütün oturumlar silinir.`,
});
