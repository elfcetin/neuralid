package neuralid.backend.db;

public enum TaskType {

    // Eski görev tipleri: yeni oturum açılmaz. Değerler V2/V5 seed'indeki task satırları ve eski
    // oturumlar okunabilsin diye duruyor.
    LOGIC, MATH, PUZZLE,
    // V5: klavye (sabit metin), fare (hedefler + slider), onay ekranındaki kod girişi
    TYPING, MOUSE, CODE_ENTRY,
    // V6: NeuralBank segmentleri. Her sayfa bir segment; profil segment başına tutulur.
    LOGIN, DASHBOARD, TRANSFER,
    // V9: davranışsal test bataryası testleri
    PARAGRAPH,
    // V11: fare testleri (hedef tıklama, slider, çizgi takibi)
    MOUSE_TARGET, MOUSE_SLIDER, MOUSE_TRACE,
    // V12: kod girişi (6 haneli kodlar; eski CODE_ENTRY'den ayrı, onun profilleriyle karışmasın) ve Stroop
    DIGIT_CODE, STROOP
}
