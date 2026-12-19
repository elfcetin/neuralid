package neuralid.backend.service.extraction;

import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;
import neuralid.backend.service.extraction.TurkishQKeyboard.Finger;
import neuralid.backend.service.extraction.TurkishQKeyboard.Hand;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// analysis/tests/test_paragraph_digraphs.py ile aynı örnekler: iki model aynı sınıflandırmayı yapmalı
class TurkishQKeyboardTest {

    @Test
    void turkishQLayout() {
        assertEquals(1.0, TurkishQKeyboard.key("ı").y());
        assertEquals(1.0, TurkishQKeyboard.key("ğ").y());
        assertEquals(2.0, TurkishQKeyboard.key("ş").y());
        assertEquals(2.0, TurkishQKeyboard.key("i").y());
        assertEquals(3.0, TurkishQKeyboard.key("ö").y());
        assertEquals(3.0, TurkishQKeyboard.key("ç").y());
        assertEquals(TurkishQKeyboard.key("u").x() + 1, TurkishQKeyboard.key("ı").x());
        for (String c : "qazxswedcrfvtgb".split("")) {
            assertEquals(Hand.LEFT, TurkishQKeyboard.key(c).hand(), c);
        }
        for (String c : "yhnujmıkölçoşpiğü".split("")) {
            assertEquals(Hand.RIGHT, TurkishQKeyboard.key(c).hand(), c);
        }
        assertEquals(Finger.RING, TurkishQKeyboard.key("ç").finger());
        assertEquals(Finger.MIDDLE, TurkishQKeyboard.key("ö").finger());
    }

    @Test
    void uppercaseFollowsTurkishRules() {
        assertEquals(TurkishQKeyboard.key("ı"), TurkishQKeyboard.key("I"));
        assertEquals(TurkishQKeyboard.key("i"), TurkishQKeyboard.key("İ"));
        assertNull(TurkishQKeyboard.key("Shift"));
        assertFalse(TurkishQKeyboard.isLetter(" "));
        assertFalse(TurkishQKeyboard.isLetter("."));
        assertTrue(TurkishQKeyboard.isTurkishLetter("Ş"));
    }

    @Test
    void distanceClasses() {
        assertTrue(TurkishQKeyboard.classify("a", "s").contains(DigraphClass.NEAR));
        assertTrue(TurkishQKeyboard.classify("e", "r").contains(DigraphClass.NEAR));
        assertTrue(TurkishQKeyboard.classify("a", "r").contains(DigraphClass.MID));
        for (String pair : new String[]{"zı", "qm", "ak", "di", "el"}) {
            assertTrue(TurkishQKeyboard.classify(pair.substring(0, 1), pair.substring(1)).contains(DigraphClass.FAR), pair);
        }
        Set<DigraphClass> repeat = TurkishQKeyboard.classify("l", "l");
        assertFalse(repeat.contains(DigraphClass.NEAR) || repeat.contains(DigraphClass.MID)
                || repeat.contains(DigraphClass.FAR) || repeat.contains(DigraphClass.SAME_FINGER));
    }

    @Test
    void handFingerAndTurkishClasses() {
        assertTrue(TurkishQKeyboard.classify("a", "k").contains(DigraphClass.HAND_SWITCH));
        assertTrue(TurkishQKeyboard.classify("a", "s").contains(DigraphClass.SAME_HAND));
        for (String pair : new String[]{"de", "ık", "ol", "un", "az", "iş", "rt"}) {
            assertTrue(TurkishQKeyboard.classify(pair.substring(0, 1), pair.substring(1)).contains(DigraphClass.SAME_FINGER), pair);
        }
        assertFalse(TurkishQKeyboard.classify("a", "s").contains(DigraphClass.SAME_FINGER));
        assertTrue(TurkishQKeyboard.classify("ç", "a").contains(DigraphClass.TURKISH));
        assertFalse(TurkishQKeyboard.classify("a", "i").contains(DigraphClass.TURKISH));
        assertTrue(TurkishQKeyboard.classify("a", "Shift").isEmpty());
    }
}
