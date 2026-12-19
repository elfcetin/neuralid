package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.CodeEntryFeatureExtractor;
import neuralid.backend.service.extraction.FeatureVector;
import neuralid.backend.service.extraction.KeyCategories;
import neuralid.backend.service.extraction.MouseFeatureExtractor;
import neuralid.backend.service.extraction.SegmentFeatures;
import neuralid.backend.service.extraction.TypingFeatureExtractor;

import java.util.Locale;
import java.util.Map;

// Özellik adlarının okunur Türkçe karşılığı: "pwd_flightMeanMs" → "Şifre yazma ritmi"
final class FeatureLabels {

    private static final Locale TURKISH = Locale.forLanguageTag("tr");

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry(AbstractFeatureExtractor.DWELL_MEAN_MS, "tuşa basılı tutma süresi"),
            Map.entry(AbstractFeatureExtractor.DWELL_STD_MS, "tuşa basılı tutma süresinin değişkenliği"),
            Map.entry(AbstractFeatureExtractor.FLIGHT_MEAN_MS, "yazma ritmi"),
            Map.entry(AbstractFeatureExtractor.FLIGHT_STD_MS, "yazma ritminin değişkenliği"),
            Map.entry(CodeEntryFeatureExtractor.TOTAL_TYPING_TIME_MS, "toplam yazma süresi"),
            Map.entry(AbstractFeatureExtractor.PAUSE_COUNT, "duraksama sayısı"),
            Map.entry(CodeEntryFeatureExtractor.CORRECTION_COUNT, "düzeltme sayısı"),
            Map.entry(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS, "ilk eyleme kadar geçen süre"),
            Map.entry(AbstractFeatureExtractor.MOUSE_SPEED_MEAN, "fare hızı"),
            Map.entry(AbstractFeatureExtractor.MOUSE_SPEED_STD, "fare hızının değişkenliği"),
            Map.entry(AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN, "fare hareketinin düzlüğü"),
            Map.entry(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS, "menüye hareket süresi"),
            Map.entry(SegmentFeatures.PASTE_COUNT, "yapıştırma sayısı"),
            Map.entry(SegmentFeatures.TAB_SWITCH_COUNT, "sekme değiştirme sayısı"));

    // Özellik adlarındaki karakter karşılıkları (TypingFeatureExtractor.token) ve tuş kategorileri
    private static final Map<String, String> KEYS = Map.of(
            "SP", "boşluk",
            "COMMA", "virgül",
            "DOT", "nokta",
            KeyCategories.LETTER, "harf",
            KeyCategories.DIGIT, "rakam",
            KeyCategories.SPACE, "boşluk");

    private FeatureLabels() {
    }

    static String segment(TaskType segment) {
        return switch (segment) {
            case LOGIN -> "Giriş";
            case DASHBOARD -> "Ana sayfa";
            case TRANSFER -> "Transfer";
            case PARAGRAPH -> "Paragraf yazma";
            default -> segment.name();
        };
    }

    static String field(BankField field) {
        return switch (field) {
            case USERNAME -> "Kullanıcı adı";
            case PASSWORD -> "Şifre";
            case RECIPIENT -> "Alıcı";
            case IBAN -> "IBAN";
            case AMOUNT -> "Tutar";
            case DESCRIPTION -> "Açıklama";
            case PARAGRAPH -> "Paragraf";
        };
    }

    // Bilinmeyen özellikte adın kendisi
    static String label(String feature) {
        String base = baseLabel(BankField.stripPrefix(feature));
        if (base == null) {
            return feature;
        }
        BankField field = BankField.ofFeature(feature);
        return field == null
                ? base.substring(0, 1).toUpperCase(TURKISH) + base.substring(1)
                : field(field) + " " + base;
    }

    private static String baseLabel(String base) {
        String label = LABELS.get(base);
        if (label != null) {
            return label;
        }
        if (base.startsWith(TypingFeatureExtractor.DWELL_PREFIX)) {
            String key = base.substring(TypingFeatureExtractor.DWELL_PREFIX.length());
            return "“" + key(key) + "” tuşuna basılı tutma süresi";
        }
        if (base.startsWith(TypingFeatureExtractor.FLIGHT_PREFIX)) {
            String[] pair = base.substring(TypingFeatureExtractor.FLIGHT_PREFIX.length()).split("_", 2);
            if (pair.length == 2) {
                return "“" + key(pair[0]) + " → " + key(pair[1]) + "” geçiş süresi";
            }
        }
        return null;
    }

    private static String key(String token) {
        return KEYS.getOrDefault(token, token);
    }

    // Değerin birimiyle yazılışı: "212 ms", sayımlarda ve oranlarda yalnızca sayı
    static String value(String feature, double value) {
        if (FeatureVector.isMillisecondFeature(feature)) {
            return number(value, 0) + " ms";
        }
        return number(value, FeatureVector.isCountFeature(feature) ? 1 : 2);
    }

    // Türkçe ondalık virgülü; gereksiz ondalık yok: 3.0 → "3", 1.25 → "1,3" (1 hane)
    static String number(double value, int maxDecimals) {
        String text = String.format(TURKISH, "%." + maxDecimals + "f", value);
        if (text.indexOf(',') >= 0) {
            text = text.replaceAll(",?0+$", "");
        }
        return text.equals("-0") ? "0" : text;
    }
}
