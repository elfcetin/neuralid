package neuralid.backend.api.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Yayında frontend aynı sunucudan gelir (Dockerfile: Vite derlemesi classpath:/static'e). "/" için Spring
 * index.html'i kendisi verir; frontend'in kendi yolları (frontend/src/routes.js: /test, /admin) dosya
 * olmadığından buraya düşer ve index.html'e yönlenir: yenileme ve doğrudan bağlantı çalışsın. Yerel
 * geliştirmede static boştur, Vite (5173) sunar; bu yollar da 404 olur (beklenen).
 */
@Controller
public class SpaForwardController {

    @GetMapping({"/test", "/test/", "/admin", "/admin/"})
    public String index() {
        return "forward:/index.html";
    }
}
