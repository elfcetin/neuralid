package neuralid.backend.api.web;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Yayın: frontend yolları index.html'e, sağlık ucu veritabanısız, CORS varsayılan kapalı (docs/PLAN.md "Yayına alma")
class WebEndpointsTest {

    @Nested
    @WebMvcTest({SpaForwardController.class, HealthController.class})
    class Default {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void frontendRoutesForwardToIndexHtml() throws Exception {
            for (String path : new String[]{"/test", "/test/", "/admin", "/admin/"}) {
                mockMvc.perform(get(path).queryParam("demo", "1"))
                        .andExpect(status().isOk())
                        .andExpect(forwardedUrl("/index.html"));
            }
        }

        @Test
        void healthAnswersWithoutTheDatabase() throws Exception {
            mockMvc.perform(get("/api/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ok"));
        }

        @Test
        void unknownApiAddressKeepsJson404() throws Exception {
            // Test sınıf yolunda static/index.html yok: sayfa adresleri de JSON 404 alır; yayında index.html döner
            mockMvc.perform(get("/api/v1/olmayan"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        void corsIsOffByDefault() throws Exception {
            mockMvc.perform(get("/api/health").header("Origin", "https://baska.example"))
                    .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        }
    }

    @Nested
    @WebMvcTest(HealthController.class)
    @TestPropertySource(properties = "neuralid.cors.allowed-origins=https://site.example, https://ikinci.example")
    class WithAllowedOrigins {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void allowedOriginGetsCorsHeaders() throws Exception {
            mockMvc.perform(options("/api/health")
                            .header("Origin", "https://ikinci.example")
                            .header("Access-Control-Request-Method", "GET")
                            .header("Access-Control-Request-Headers", "X-Admin-Token"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "https://ikinci.example"));
        }

        @Test
        void otherOriginsAreRefused() throws Exception {
            mockMvc.perform(options("/api/health")
                            .header("Origin", "https://baska.example")
                            .header("Access-Control-Request-Method", "GET"))
                    .andExpect(status().isForbidden());
        }
    }
}
