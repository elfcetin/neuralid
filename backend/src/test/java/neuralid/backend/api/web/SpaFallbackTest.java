package neuralid.backend.api.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpaFallbackTest {

    @Test
    void unknownPageAddressesGetTheFrontend() {
        assertTrue(SpaFallback.wantsPage("GET", "/olmayan-sayfa"));
        assertTrue(SpaFallback.wantsPage("GET", "/test/eski/bir/yol"));
        assertTrue(SpaFallback.wantsPage("HEAD", "/hakkinda"));
    }

    @Test
    void apiFilesAndOtherMethodsKeepJson404() {
        assertFalse(SpaFallback.wantsPage("GET", "/api"));
        assertFalse(SpaFallback.wantsPage("GET", "/api/v1/yok"));
        assertFalse(SpaFallback.wantsPage("GET", "/assets/index-abc.js"));
        assertFalse(SpaFallback.wantsPage("GET", "/robots.txt"));
        assertFalse(SpaFallback.wantsPage("POST", "/olmayan-sayfa"));
        assertFalse(SpaFallback.wantsPage("GET", null));
    }
}
