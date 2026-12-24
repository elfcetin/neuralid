package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.verification.ScaledManhattan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Hizalamaya dayalı hata ölçümü (PARAGRAPH, algo-v2 Parça A)
class TextEntryErrorsTest {

    private static final long START = 1_700_000_000_000L;
    private static final double EPS = 1e-9;
    private static final String TARGET = "sisli bir kış akşamı";
    private static final char BACKSPACE = '⌫';

    // Her karakter (⌫ = silme) step ms arayla basılır; alan odağı başta
    private static List<NewInteractionEvent> typing(String keys, long step) {
        List<NewInteractionEvent> events = new ArrayList<>();
        events.add(new NewInteractionEvent(EventType.FOCUS, START, "paragraph", 0));
        long t = 0;
        for (int cp : keys.codePoints().toArray()) {
            t += step;
            if (cp == BACKSPACE) {
                events.add(new NewInteractionEvent(EventType.DELETION, START + t, null, events.size()));
            } else {
                events.add(new NewInteractionEvent(EventType.KEYSTROKE, START + t, Character.toString(cp), events.size()));
            }
        }
        return events;
    }

    private static TextEntryErrors.Result analyze(String keys) {
        return TextEntryErrors.analyze(typing(keys, 100), TARGET);
    }

    @Test
    void perfectTypingHasNoErrors() {
        TextEntryErrors.Result r = analyze(TARGET);
        assertEquals(0, r.errorKeys());
        assertEquals(0, r.uncorrectedErrors());
        assertEquals(TARGET.length(), r.characterKeys());
    }

    // Eski konum karşılaştırması eksik "ı"dan sonraki her basışı hatalı sayar; hizalama tek hata sayar
    @Test
    void aMissingCharacterIsOneErrorNotACascade() {
        String keys = "sisli bir kş akşamı";
        TextEntryErrors.Result r = analyze(keys);
        assertEquals(1, r.errorKeys());
        assertEquals(1, r.uncorrectedErrors());

        var old = ParagraphFeatureExtractor.Typed.replay(typing(keys, 100), TARGET);
        assertEquals(8, old.wrongKeys()); // "ş akşamı" kaymış: 8 basış
    }

    @Test
    void anExtraCharacterIsOneError() {
        TextEntryErrors.Result r = analyze("sisli bir kıış akşamı");
        assertEquals(1, r.errorKeys());
        assertEquals(1, r.uncorrectedErrors());
    }

    @Test
    void aSubstitutionIsOneError() {
        TextEntryErrors.Result r = analyze("sisli bir kuş akşamı");
        assertEquals(1, r.errorKeys());
        assertEquals(1, r.uncorrectedErrors());
    }

    @Test
    void aTranspositionIsOneError() {
        TextEntryErrors.Result r = analyze("sisli bir kşı akşamı");
        assertEquals(1, r.errorKeys());
        assertEquals(1, r.uncorrectedErrors());
    }

    // "kx⌫ış": x hatalı, silinip düzeltildi; fark etme ve düzeltme süreleri
    @Test
    void correctedErrorTimings() {
        List<NewInteractionEvent> events = typing("sisli bir kx", 100);
        long t = 1200; // x 1200'de
        events.add(new NewInteractionEvent(EventType.DELETION, START + t + 400, null, events.size()));   // 400 ms sonra fark etti
        events.add(new NewInteractionEvent(EventType.KEYSTROKE, START + t + 650, "ı", events.size()));   // 250 ms'de düzeltti
        events.add(new NewInteractionEvent(EventType.KEYSTROKE, START + t + 750, "ş", events.size()));

        TextEntryErrors.Result r = TextEntryErrors.analyze(events, TARGET);
        assertEquals(1, r.errorKeys());
        assertEquals(1, r.correctedErrors());
        assertEquals(0, r.uncorrectedErrors());
        assertEquals(1, r.deletionKeys());
        assertEquals(List.of(400L), r.noticeMs());
        assertEquals(List.of(250L), r.fixMs());
        // Hata sonrası 3 aralık: 400 (silme), 250 (ı), 100 (ş)
        assertEquals(List.of(400L, 250L, 100L), r.postErrorIntervals());
    }

    // Hatadan sonra iki doğru karakter yazılıp üç silmeyle dönülürse: silinen doğru karakterler hata değil
    @Test
    void deletingCorrectCharactersToReachAnErrorIsNotAnError() {
        TextEntryErrors.Result r = analyze("sisli bir kxş ⌫⌫⌫ış akşamı");
        assertEquals(1, r.errorKeys());
        assertEquals(1, r.correctedErrors());
        assertEquals(0, r.uncorrectedErrors());
        assertEquals(3, r.deletionKeys());
        assertEquals(List.of(300L), r.noticeMs()); // x → ilk silme: ş ve boşluktan sonra
    }

    @Test
    void consecutiveErrorsAreCountedWithoutADeletionBetween() {
        TextEntryErrors.Result r = analyze("sisli bir kxyz");
        assertEquals(3, r.errorKeys());
        assertEquals(2, r.consecutiveErrors());

        TextEntryErrors.Result broken = analyze("sisli bir kx⌫y");
        assertEquals(2, broken.errorKeys());
        assertEquals(0, broken.consecutiveErrors());
    }

    // "Tekrar yaz": önceki denemenin hatası sayılır ama düzeltilmiş sayılmaz; son metin yalnızca ikinci deneme
    @Test
    void resetStartsTheTextAgain() {
        List<NewInteractionEvent> events = typing("sx", 100);
        events.add(new NewInteractionEvent(EventType.FOCUS, START + 500, ParagraphFeatureExtractor.RESET_MARKER, events.size()));
        events.add(new NewInteractionEvent(EventType.FOCUS, START + 510, "paragraph", events.size()));
        events.add(new NewInteractionEvent(EventType.KEYSTROKE, START + 600, "s", events.size()));
        events.add(new NewInteractionEvent(EventType.KEYSTROKE, START + 700, "i", events.size()));

        TextEntryErrors.Result r = TextEntryErrors.analyze(events, TARGET);
        assertEquals(1, r.errorKeys());
        assertEquals(0, r.correctedErrors());
        assertEquals(0, r.uncorrectedErrors());
        assertEquals(2, r.finalLength());
    }

    // Hatasız oturum: oranlar 0, süre ve ritim özellikleri eksik (NaN), 0 değil
    @Test
    void errorFreeSessionHasMissingTimings() {
        FeatureVector v = new ParagraphFeatureExtractor().extract(new ExtractionContext(UUID.randomUUID(),
                TaskType.PARAGRAPH, START, START + 60_000, typing(TARGET, 100), TARGET));
        assertEquals(0, v.get("para_alignedErrorsPer100"), EPS);
        assertEquals(0, v.get("para_backspacesPer100"), EPS);
        for (String f : List.of("errorNoticeMs", "errorFixMs", "postErrorIntervalMs", "postErrorSlowdown")) {
            assertTrue(Double.isNaN(v.get("para_" + f)), f);
            assertTrue(FeatureVector.mayBeMissing("para_" + f), f);
        }
        assertFalse(FeatureVector.mayBeMissing("para_alignedErrorsPer100"));
    }

    @Test
    void onlyDesignatedFeaturesMayBeMissing() {
        FeatureVector.Builder b = FeatureVector.builder().put("para_errorNoticeMs", Double.NaN);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> b.put("para_dwellMeanMs", Double.NaN));
    }

    @Test
    void keysOutsideTheFieldAreIgnored() {
        List<NewInteractionEvent> events = List.of(
                new NewInteractionEvent(EventType.KEYSTROKE, START, "x", 0),
                new NewInteractionEvent(EventType.KEYSTROKE, START + 100, "Shift", 1));
        TextEntryErrors.Result r = TextEntryErrors.analyze(events, TARGET);
        assertEquals(0, r.characterKeys());
    }

    // Paragraf vektöründe: özellikler var, sayım/ms tabanları doğru; algo-v2'de skora bunlar girer, eski
    // errorsPer100 girmez
    @Test
    void alignedErrorFeaturesReplaceTheOldErrorRateInTheScore() {
        FeatureVector v = new ParagraphFeatureExtractor().extract(new ExtractionContext(UUID.randomUUID(),
                TaskType.PARAGRAPH, START, START + 60_000, typing("sisli bir kş akşamı", 100), TARGET));
        // 19 basış, 1 hata
        assertEquals(100.0 / 19, v.get("para_alignedErrorsPer100"), EPS);
        assertEquals(100.0 / 19, v.get("para_uncorrectedErrorsPer100"), EPS);
        assertEquals(8 * 100.0 / 19, v.get("para_errorsPer100"), EPS); // eski ölçüm değişmedi
        // Tek hata: tek olaydan türeyen hata sonrası ritim ölçülmez (MIN_ERROR_EVENTS = 3, Parça C "A")
        assertTrue(Double.isNaN(v.get("para_postErrorIntervalMs")));
        assertTrue(Double.isNaN(v.get("para_postErrorSlowdown")));
        assertTrue(Double.isNaN(v.get("para_errorNoticeMs"))); // düzeltilen hata yok: eksik
        assertTrue(Double.isNaN(v.get("para_errorFixMs")));

        for (String f : ParagraphFeatureExtractor.ERROR_FEATURES) {
            String name = "para_" + f;
            assertTrue(List.of(v.names()).contains(name), name);
            assertTrue(ScaledManhattan.isScored(TaskType.PARAGRAPH, name), name);
        }
        assertTrue(FeatureVector.isCountFeature("para_alignedErrorsPer100"));
        assertTrue(FeatureVector.isMillisecondFeature("para_errorNoticeMs"));
        assertTrue(FeatureVector.isMillisecondFeature("para_postErrorIntervalMs"));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_errorsPer100"));
        assertFalse(ScaledManhattan.isScored(TaskType.PARAGRAPH, "para_correctionCount"));
    }
}
