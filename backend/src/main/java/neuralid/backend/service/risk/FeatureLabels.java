package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.CodeEntryFeatureExtractor;
import neuralid.backend.service.extraction.FeatureVector;
import neuralid.backend.service.extraction.KeyCategories;
import neuralid.backend.service.extraction.MouseFeatureExtractor;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
import neuralid.backend.service.extraction.SegmentFeatures;
import neuralid.backend.service.extraction.SliderFeatureExtractor;
import neuralid.backend.service.extraction.TargetFeatureExtractor;
import neuralid.backend.service.extraction.TraceFeatureExtractor;
import neuralid.backend.service.extraction.TurkishQKeyboard.DigraphClass;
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
            Map.entry(SegmentFeatures.TAB_SWITCH_COUNT, "sekme değiştirme sayısı"),
            Map.entry(ParagraphFeatureExtractor.TURKISH_DWELL_MEAN_MS, "Türkçe harflere (ç ğ ı ö ş ü) basılı tutma süresi"),
            Map.entry(ParagraphFeatureExtractor.FAR_NEAR_RATIO, "uzak / yakın tuş geçişi oranı"),
            Map.entry(ParagraphFeatureExtractor.ERRORS_PER_100, "hata oranı (100 karakterde)"),
            Map.entry(ParagraphFeatureExtractor.PAUSES_PER_100, "yarım saniyeyi aşan duraksama (100 tuşta)"),
            Map.entry(ParagraphFeatureExtractor.PAUSE_TOTAL_MS, "yarım saniyeyi aşan duraksamaların toplam süresi"),
            // Fare testleri (adın kendisi test önekli)
            Map.entry(TargetFeatureExtractor.MOVE_TIME_MEAN_MS, "hedefe hareket süresi"),
            Map.entry(TargetFeatureExtractor.FITTS_SLOPE_MS, "hedef zorluğuna göre yavaşlama (Fitts eğimi)"),
            Map.entry(TargetFeatureExtractor.FITTS_INTERCEPT_MS, "hedefe başlama süresi (Fitts sabiti)"),
            Map.entry(TargetFeatureExtractor.PATH_EFFICIENCY_MEAN, "hedefe giden yolun düzlüğü"),
            Map.entry(TargetFeatureExtractor.PEAK_SPEED_MEAN, "hedefe hareketin tepe hızı"),
            Map.entry(TargetFeatureExtractor.OVERSHOOT_COUNT, "hedefi aşma sayısı"),
            Map.entry(TargetFeatureExtractor.SUBMOVEMENTS_MEAN, "hedef başına alt hareket sayısı"),
            Map.entry(TargetFeatureExtractor.PRE_CLICK_PAUSE_MEDIAN_MS, "tıklamadan önceki duraksama"),
            Map.entry(TargetFeatureExtractor.CLICK_HOLD_MEDIAN_MS, "tıklamada basılı tutma süresi"),
            Map.entry(TargetFeatureExtractor.MISS_COUNT, "hedefi ıskalama sayısı"),
            Map.entry(SliderFeatureExtractor.OVERSHOOT_COUNT, "slider'da hedefi aşma sayısı"),
            Map.entry(SliderFeatureExtractor.REVERSAL_COUNT, "slider'da geri düzeltme sayısı"),
            Map.entry(SliderFeatureExtractor.DRAG_PEAK_SPEED_MEAN, "sürüklemenin tepe hızı"),
            Map.entry(SliderFeatureExtractor.DRAG_SPEED_MEAN, "sürükleme hızı"),
            Map.entry(SliderFeatureExtractor.TIME_TO_PEAK_RATIO_MEAN, "sürüklemede tepe hıza varış anı"),
            Map.entry(SliderFeatureExtractor.TIME_TO_FINAL_MEAN_MS, "slider'da son ayara kadar süre"),
            Map.entry(SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT, "bıraktıktan sonra düzeltme sayısı"),
            Map.entry(SliderFeatureExtractor.FINAL_ERROR_MEAN, "slider'da hedefe kalan uzaklık"),
            Map.entry(TraceFeatureExtractor.DEVIATION_RMS, "çizgiden ortalama sapma"),
            Map.entry(TraceFeatureExtractor.DEVIATION_MAX, "çizgiden en büyük sapma"),
            Map.entry(TraceFeatureExtractor.SPEED_MEAN, "çizgi takip hızı"),
            Map.entry(TraceFeatureExtractor.SPEED_CV, "çizgi takip hızının değişkenliği"),
            Map.entry(TraceFeatureExtractor.CORRECTION_COUNT, "çizgiye dönüş (düzeltme) sayısı"),
            Map.entry(TraceFeatureExtractor.CORNER_SPEED_RATIO, "köşelerde yavaşlama (köşe / düz hız)"),
            Map.entry(TraceFeatureExtractor.DURATION_MS, "çizgi takip süresi"));

    // Türkçe Q klavye harf çifti kategorileri (ParagraphFeatureExtractor.digraphMean/Median)
    private static final Map<DigraphClass, String> DIGRAPH_CLASSES = Map.of(
            DigraphClass.NEAR, "yakın tuşlar arası",
            DigraphClass.MID, "orta uzaklıktaki tuşlar arası",
            DigraphClass.FAR, "uzak tuşlar arası",
            DigraphClass.SAME_HAND, "aynı elle",
            DigraphClass.HAND_SWITCH, "el değiştirerek",
            DigraphClass.SAME_FINGER, "aynı parmakla",
            DigraphClass.TURKISH, "Türkçe harfli");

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
            case MOUSE_TARGET -> "Hedef tıklama";
            case MOUSE_SLIDER -> "Slider";
            case MOUSE_TRACE -> "Çizgi takibi";
            case DIGIT_CODE -> "Kod girişi";
            case STROOP -> "Stroop";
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
            case CODE -> "Kod";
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
        for (DigraphClass c : DigraphClass.values()) {
            if (base.equals(ParagraphFeatureExtractor.digraphMean(c))) {
                return DIGRAPH_CLASSES.get(c) + " geçiş süresi";
            }
            if (base.equals(ParagraphFeatureExtractor.digraphMedian(c))) {
                return DIGRAPH_CLASSES.get(c) + " geçiş süresi (medyan)";
            }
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
