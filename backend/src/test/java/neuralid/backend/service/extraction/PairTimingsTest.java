package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Yönlü harf çiftlerinin down-to-down / up-to-down süreleri (algo-v2 Parça B)
class PairTimingsTest {

    private static final double EPS = 1e-9;
    private static final List<int[]> AR_RA = List.of(new int[]{'a', 'r'}, new int[]{'r', 'a'});

    @Test
    void textPairsAreDirectionalAndFrequentEnough() {
        var names = PairTimings.names(ParagraphFeatureExtractor.TEXT_PAIRS);
        assertEquals(17, names.size());
        // Ters yönler ayrı çift
        assertTrue(names.containsAll(List.of("is", "si", "al", "la", "de", "ed", "il", "li")));
        assertTrue(names.contains("şa"));
        // ≥ 4 kez geçen her çift; "ra" 4'ün altında, listede yok
        assertTrue(!names.contains("ra"));
        assertEquals(List.of("ar"), List.copyOf(PairTimings.names(PairTimings.textPairs("ar ar ar AR ra", 4))));
    }

    @Test
    void downToDownUpToDownAndNormalizedDuration() {
        // "ar" üç kez: dd 200, 220, 240; a 100 ms basılı → ud 100, 120, 140
        Events e = new Events();
        long t = 0;
        for (int i = 0; i < 3; i++) {
            e.press(t, "a", t + 100).press(t + 200 + 20 * i, "r", t + 280 + 20 * i).key(t + 600, " ").keyUp(t + 650, " ");
            t += 1000;
        }
        FeatureVector v = extract(e.list, AR_RA);
        assertEquals(220, v.get("para_dd_a_r"), EPS);
        assertEquals(120, v.get("para_ud_a_r"), EPS);
        assertEquals(1.0, v.get("para_ddn_a_r"), EPS);          // tek geçiş tipi: kişinin olağan hızı
        assertEquals(40 / 3.0, v.get("para_ddMad_a_r"), EPS);    // |200-220|, 0, |240-220|
        assertEquals(3, v.get("para_ddCount_a_r"), EPS);
        // "ra" hiç yazılmadı: eksik, sayısı 0
        assertTrue(Double.isNaN(v.get("para_dd_r_a")) && Double.isNaN(v.get("para_ud_r_a")));
        assertEquals(0, v.get("para_ddCount_r_a"), EPS);
    }

    @Test
    void rolloverGivesNegativeUpToDownAndDeletionBreaksThePair() {
        Events e = new Events();
        for (int i = 0; i < 3; i++) {
            long t = i * 1000L;
            e.key(t, "a").key(t + 80, "r").keyUp(t + 120, "a").keyUp(t + 160, "r");   // r, a bırakılmadan
        }
        e.key(5000, "a").keyUp(5050, "a").add(EventType.DELETION, 5100, null).key(5200, "r").keyUp(5250, "r");
        FeatureVector v = extract(e.list, AR_RA);
        assertEquals(80, v.get("para_dd_a_r"), EPS);
        assertEquals(-40, v.get("para_ud_a_r"), EPS);
        assertEquals(3, v.get("para_ddCount_a_r"), EPS);         // silmeli dördüncü sayılmadı
    }

    @Test
    void turkishLettersAndShiftAreNormalized() {
        // "Şa": Shift + Ş basılır, Shift önce bırakılır, "ş" bırakılır
        Events e = new Events();
        for (int i = 0; i < 3; i++) {
            long t = i * 1000L;
            e.key(t, "Shift").key(t + 10, "Ş").keyUp(t + 50, "Shift").keyUp(t + 90, "ş").press(t + 150, "a", t + 220);
        }
        FeatureVector v = extract(e.list, List.of(new int[]{'ş', 'a'}));
        assertEquals(140, v.get("para_dd_ş_a"), EPS);
        assertEquals(60, v.get("para_ud_ş_a"), EPS);
        // I → ı (Türkçe küçültme)
        assertEquals('ı', (int) TurkishQKeyboard.normalize("I"));
    }

    @Test
    void tooFewSamplesAreMissing() {
        Events e = new Events().press(0, "a", 50).press(200, "r", 260).press(1000, "a", 1050).press(1180, "r", 1230);
        FeatureVector v = extract(e.list, AR_RA);
        assertEquals(2, v.get("para_ddCount_a_r"), EPS);
        assertTrue(Double.isNaN(v.get("para_dd_a_r")));
        assertTrue(Double.isNaN(v.get("para_ddn_a_r")));
        assertTrue(FeatureVector.mayBeMissing("para_dd_a_r") && FeatureVector.mayBeMissing("para_ud_a_r"));
        assertTrue(FeatureVector.isMillisecondFeature("para_dd_a_r") && FeatureVector.isMillisecondFeature("para_ud_a_r"));
    }

    private static FeatureVector extract(List<NewInteractionEvent> events, List<int[]> pairs) {
        FeatureVector.Builder b = FeatureVector.builder();
        PairTimings.put(List.of(events), pairs, "para_", b);
        return b.build();
    }

    private static final class Events {
        final List<NewInteractionEvent> list = new ArrayList<>();

        Events add(EventType type, long t, String value) {
            list.add(new NewInteractionEvent(type, t, value, list.size()));
            return this;
        }

        Events key(long t, String k) {
            return add(EventType.KEYSTROKE, t, k);
        }

        Events keyUp(long t, String k) {
            return add(EventType.KEY_UP, t, k);
        }

        Events press(long down, String k, long up) {
            return key(down, k).keyUp(up, k);
        }
    }
}
