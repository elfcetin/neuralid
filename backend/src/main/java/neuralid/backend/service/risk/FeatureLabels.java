package neuralid.backend.service.risk;

import neuralid.backend.db.ContentLanguage;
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

// Özellik adlarının okunur karşılığı: "pwd_flightMeanMs" → "Şifre yazma ritmi" / "Password typing rhythm".
// Dil parametresi olmayan yöntemler Türkçedir (admin paneli ve kayıtlı nedenler).
final class FeatureLabels {

    private static final Locale TURKISH = Locale.forLanguageTag("tr");
    private static final ContentLanguage TR = ContentLanguage.TR;

    private static final Map<String, String> LABELS_TR = Map.ofEntries(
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

    private static final Map<String, String> LABELS_EN = Map.ofEntries(
            Map.entry(AbstractFeatureExtractor.DWELL_MEAN_MS, "key hold time"),
            Map.entry(AbstractFeatureExtractor.DWELL_STD_MS, "variability of key hold time"),
            Map.entry(AbstractFeatureExtractor.FLIGHT_MEAN_MS, "typing rhythm"),
            Map.entry(AbstractFeatureExtractor.FLIGHT_STD_MS, "variability of typing rhythm"),
            Map.entry(CodeEntryFeatureExtractor.TOTAL_TYPING_TIME_MS, "total typing time"),
            Map.entry(AbstractFeatureExtractor.PAUSE_COUNT, "number of pauses"),
            Map.entry(CodeEntryFeatureExtractor.CORRECTION_COUNT, "number of corrections"),
            Map.entry(AbstractFeatureExtractor.FIRST_ACTION_LATENCY_MS, "time to first action"),
            Map.entry(AbstractFeatureExtractor.MOUSE_SPEED_MEAN, "mouse speed"),
            Map.entry(AbstractFeatureExtractor.MOUSE_SPEED_STD, "variability of mouse speed"),
            Map.entry(AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN, "straightness of mouse movement"),
            Map.entry(MouseFeatureExtractor.TARGET_MOVE_TIME_MEAN_MS, "time to move to the menu"),
            Map.entry(SegmentFeatures.PASTE_COUNT, "number of pastes"),
            Map.entry(SegmentFeatures.TAB_SWITCH_COUNT, "number of tab switches"),
            Map.entry(ParagraphFeatureExtractor.TURKISH_DWELL_MEAN_MS, "hold time of Turkish letters (ç ğ ı ö ş ü)"),
            Map.entry(ParagraphFeatureExtractor.FAR_NEAR_RATIO, "far / near key transition ratio"),
            Map.entry(ParagraphFeatureExtractor.ERRORS_PER_100, "error rate (per 100 characters)"),
            Map.entry(ParagraphFeatureExtractor.PAUSES_PER_100, "pauses over half a second (per 100 keys)"),
            Map.entry(ParagraphFeatureExtractor.PAUSE_TOTAL_MS, "total time of pauses over half a second"),
            Map.entry(TargetFeatureExtractor.MOVE_TIME_MEAN_MS, "time to move to the target"),
            Map.entry(TargetFeatureExtractor.FITTS_SLOPE_MS, "slowing down with target difficulty (Fitts slope)"),
            Map.entry(TargetFeatureExtractor.FITTS_INTERCEPT_MS, "time to start towards the target (Fitts intercept)"),
            Map.entry(TargetFeatureExtractor.PATH_EFFICIENCY_MEAN, "straightness of the path to the target"),
            Map.entry(TargetFeatureExtractor.PEAK_SPEED_MEAN, "peak speed towards the target"),
            Map.entry(TargetFeatureExtractor.OVERSHOOT_COUNT, "number of target overshoots"),
            Map.entry(TargetFeatureExtractor.SUBMOVEMENTS_MEAN, "sub-movements per target"),
            Map.entry(TargetFeatureExtractor.PRE_CLICK_PAUSE_MEDIAN_MS, "pause before clicking"),
            Map.entry(TargetFeatureExtractor.CLICK_HOLD_MEDIAN_MS, "button hold time when clicking"),
            Map.entry(TargetFeatureExtractor.MISS_COUNT, "number of missed targets"),
            Map.entry(SliderFeatureExtractor.OVERSHOOT_COUNT, "number of slider overshoots"),
            Map.entry(SliderFeatureExtractor.REVERSAL_COUNT, "number of slider back-corrections"),
            Map.entry(SliderFeatureExtractor.DRAG_PEAK_SPEED_MEAN, "peak drag speed"),
            Map.entry(SliderFeatureExtractor.DRAG_SPEED_MEAN, "drag speed"),
            Map.entry(SliderFeatureExtractor.TIME_TO_PEAK_RATIO_MEAN, "point of peak speed while dragging"),
            Map.entry(SliderFeatureExtractor.TIME_TO_FINAL_MEAN_MS, "time to the final slider position"),
            Map.entry(SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT, "corrections after release"),
            Map.entry(SliderFeatureExtractor.FINAL_ERROR_MEAN, "remaining distance to the slider target"),
            Map.entry(TraceFeatureExtractor.DEVIATION_RMS, "average deviation from the line"),
            Map.entry(TraceFeatureExtractor.DEVIATION_MAX, "largest deviation from the line"),
            Map.entry(TraceFeatureExtractor.SPEED_MEAN, "line tracing speed"),
            Map.entry(TraceFeatureExtractor.SPEED_CV, "variability of line tracing speed"),
            Map.entry(TraceFeatureExtractor.CORRECTION_COUNT, "number of returns to the line (corrections)"),
            Map.entry(TraceFeatureExtractor.CORNER_SPEED_RATIO, "slowing at corners (corner / straight speed)"),
            Map.entry(TraceFeatureExtractor.DURATION_MS, "line tracing time"));

    // Türkçe Q klavye harf çifti kategorileri (ParagraphFeatureExtractor.digraphMean/Median)
    private static final Map<DigraphClass, String> DIGRAPH_CLASSES_TR = Map.of(
            DigraphClass.NEAR, "yakın tuşlar arası",
            DigraphClass.MID, "orta uzaklıktaki tuşlar arası",
            DigraphClass.FAR, "uzak tuşlar arası",
            DigraphClass.SAME_HAND, "aynı elle",
            DigraphClass.HAND_SWITCH, "el değiştirerek",
            DigraphClass.SAME_FINGER, "aynı parmakla",
            DigraphClass.TURKISH, "Türkçe harfli");

    private static final Map<DigraphClass, String> DIGRAPH_CLASSES_EN = Map.of(
            DigraphClass.NEAR, "near-key",
            DigraphClass.MID, "mid-distance key",
            DigraphClass.FAR, "far-key",
            DigraphClass.SAME_HAND, "same-hand",
            DigraphClass.HAND_SWITCH, "hand-switch",
            DigraphClass.SAME_FINGER, "same-finger",
            DigraphClass.TURKISH, "Turkish-letter");

    // Özellik adlarındaki karakter karşılıkları (TypingFeatureExtractor.token) ve tuş kategorileri
    private static final Map<String, String> KEYS_TR = Map.of(
            "SP", "boşluk",
            "COMMA", "virgül",
            "DOT", "nokta",
            KeyCategories.LETTER, "harf",
            KeyCategories.DIGIT, "rakam",
            KeyCategories.SPACE, "boşluk");

    private static final Map<String, String> KEYS_EN = Map.of(
            "SP", "space",
            "COMMA", "comma",
            "DOT", "full stop",
            KeyCategories.LETTER, "letter",
            KeyCategories.DIGIT, "digit",
            KeyCategories.SPACE, "space");

    private FeatureLabels() {
    }

    static String segment(TaskType segment) {
        return segment(segment, TR);
    }

    static String segment(TaskType segment, ContentLanguage lang) {
        if (lang == ContentLanguage.EN) {
            return switch (segment) {
                case LOGIN -> "Sign-in";
                case DASHBOARD -> "Home page";
                case TRANSFER -> "Transfer";
                case PARAGRAPH -> "Paragraph typing";
                case MOUSE_TARGET -> "Target clicking";
                case MOUSE_SLIDER -> "Slider";
                case MOUSE_TRACE -> "Line tracing";
                case DIGIT_CODE -> "Code entry";
                case STROOP -> "Stroop";
                default -> segment.name();
            };
        }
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
        return field(field, TR);
    }

    static String field(BankField field, ContentLanguage lang) {
        if (lang == ContentLanguage.EN) {
            return switch (field) {
                case USERNAME -> "Username";
                case PASSWORD -> "Password";
                case RECIPIENT -> "Recipient";
                case IBAN -> "IBAN";
                case AMOUNT -> "Amount";
                case DESCRIPTION -> "Description";
                case PARAGRAPH -> "Paragraph";
                case CODE -> "Code";
            };
        }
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
        return label(feature, TR);
    }

    static String label(String feature, ContentLanguage lang) {
        boolean en = lang == ContentLanguage.EN;
        String base = baseLabel(BankField.stripPrefix(feature), en);
        if (base == null) {
            return feature;
        }
        BankField field = BankField.ofFeature(feature);
        if (field == null) {
            return base.substring(0, 1).toUpperCase(en ? Locale.ROOT : TURKISH) + base.substring(1);
        }
        return field(field, lang) + " " + base;
    }

    private static String baseLabel(String base, boolean en) {
        String label = (en ? LABELS_EN : LABELS_TR).get(base);
        if (label != null) {
            return label;
        }
        Map<DigraphClass, String> classes = en ? DIGRAPH_CLASSES_EN : DIGRAPH_CLASSES_TR;
        for (DigraphClass c : DigraphClass.values()) {
            if (base.equals(ParagraphFeatureExtractor.digraphMean(c))) {
                return classes.get(c) + (en ? " transition time" : " geçiş süresi");
            }
            if (base.equals(ParagraphFeatureExtractor.digraphMedian(c))) {
                return classes.get(c) + (en ? " transition time (median)" : " geçiş süresi (medyan)");
            }
        }
        if (base.startsWith(TypingFeatureExtractor.DWELL_PREFIX)) {
            String key = key(base.substring(TypingFeatureExtractor.DWELL_PREFIX.length()), en);
            return en ? "hold time of the “" + key + "” key" : "“" + key + "” tuşuna basılı tutma süresi";
        }
        if (base.startsWith(TypingFeatureExtractor.FLIGHT_PREFIX)) {
            String[] pair = base.substring(TypingFeatureExtractor.FLIGHT_PREFIX.length()).split("_", 2);
            if (pair.length == 2) {
                return "“" + key(pair[0], en) + " → " + key(pair[1], en) + (en ? "” transition time" : "” geçiş süresi");
            }
        }
        return null;
    }

    private static String key(String token, boolean en) {
        return (en ? KEYS_EN : KEYS_TR).getOrDefault(token, token);
    }

    // Değerin birimiyle yazılışı: "212 ms", sayımlarda ve oranlarda yalnızca sayı
    static String value(String feature, double value) {
        return value(feature, value, TR);
    }

    static String value(String feature, double value, ContentLanguage lang) {
        if (FeatureVector.isMillisecondFeature(feature)) {
            return number(value, 0, lang) + " ms";
        }
        return number(value, FeatureVector.isCountFeature(feature) ? 1 : 2, lang);
    }

    // Türkçe ondalık virgülü; gereksiz ondalık yok: 3.0 → "3", 1.25 → "1,3" (1 hane). İngilizcede nokta: "1.3"
    static String number(double value, int maxDecimals) {
        return number(value, maxDecimals, TR);
    }

    static String number(double value, int maxDecimals, ContentLanguage lang) {
        boolean en = lang == ContentLanguage.EN;
        char separator = en ? '.' : ',';
        String text = String.format(en ? Locale.ROOT : TURKISH, "%." + maxDecimals + "f", value);
        if (text.indexOf(separator) >= 0) {
            text = text.replaceAll((en ? "\\." : ",") + "?0+$", "");
        }
        return text.equals("-0") ? "0" : text;
    }
}
