package neuralid.backend.api.web;

/**
 * Bilinmeyen adres: API değilse ve bir dosya adresine benzemiyorsa (son parçada nokta yok) bir sayfa
 * isteğidir. O zaman tarayıcıya frontend'in index.html'i 404 durumuyla verilir; frontend adresi tanımaz ve
 * "Sayfa bulunamadı" gösterir (routes.js NOT_FOUND). API ve eksik dosyalar (/assets/x.js) JSON 404 alır.
 */
public final class SpaFallback {

    private SpaFallback() {
    }

    public static boolean wantsPage(String method, String path) {
        if (!"GET".equals(method) && !"HEAD".equals(method)) return false;
        if (path == null || path.equals("/api") || path.startsWith("/api/")) return false;
        String last = path.substring(path.lastIndexOf('/') + 1);
        return !last.contains(".");
    }
}
