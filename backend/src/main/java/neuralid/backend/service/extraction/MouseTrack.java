package neuralid.backend.service.extraction;

import neuralid.backend.db.EventType;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.service.extraction.AbstractFeatureExtractor.MousePoint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fare testlerinin ortak hareket ölçümleri (MOUSE_TARGET, MOUSE_SLIDER, MOUSE_TRACE extractor'ları ve
 * BOT_MOUSE kuralı).
 *
 * <p>Zaman: olay zamanı epoch ms, tam sayı (istemci 0,01 ms çözünürlükle ölçer, gönderirken yuvarlar).
 * Tarayıcının birleştirdiği örnekler aynı milisaniyeye düşebilir; bu yüzden hız ham noktalardan değil
 * {@link #RESAMPLE_MS} aralıklı yeniden örneklenmiş yoldan (doğrusal ara değer) hesaplanır. Bu, hem sıfır
 * süreye bölmeyi hem de örnekleme hızının (60 Hz fare, 1000 Hz oyun faresi) hız ölçümünü değiştirmesini önler.
 * Yol uzunluğu ve sapma gibi geometrik ölçümler ham noktalardan.
 */
public final class MouseTrack {

    // Yeniden örnekleme adımı (ms)
    public static final long RESAMPLE_MS = 10;
    // Bundan yavaş hareket durmuş sayılır (px/ms; 20 px/sn)
    public static final double REST_SPEED = 0.02;

    private MouseTrack() {
    }

    // "x,y" (alana göre 0–1) → alan pikseli; bozuk değer için null
    static MousePoint point(NewInteractionEvent event, double width, double height) {
        MousePoint p = AbstractFeatureExtractor.parseMousePoint(event);
        return p == null ? null : new MousePoint(p.timestamp(), p.x() * width, p.y() * height);
    }

    static boolean isPointer(NewInteractionEvent event) {
        return event.eventType() == EventType.POINTER_MOVE || event.eventType() == EventType.POINTER_DOWN
                || event.eventType() == EventType.POINTER_UP;
    }

    // Olay değerindeki ':' ile ayrılmış i. tam sayı; yoksa ya da bozuksa null
    static Integer intPart(String value, int index) {
        if (value == null) {
            return null;
        }
        String[] parts = value.split(":", -1);
        if (index >= parts.length) {
            return null;
        }
        try {
            return Integer.parseInt(parts[index].trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static double pathLength(List<MousePoint> points) {
        double length = 0;
        for (int i = 1; i < points.size(); i++) {
            length += points.get(i - 1).distanceTo(points.get(i));
        }
        return length;
    }

    /**
     * {@link #RESAMPLE_MS} aralıklı yol: ilk noktadan son noktaya, doğrusal ara değerle. Aynı zamanlı
     * noktalardan sonuncusu alınır; zaman geri giderse o nokta atlanır. Tek nokta ya da sıfır süre: girdi.
     */
    static List<MousePoint> resample(List<MousePoint> points) {
        List<MousePoint> clean = new ArrayList<>();
        for (MousePoint p : points) {
            if (!clean.isEmpty() && p.timestamp() < clean.getLast().timestamp()) {
                continue;
            }
            if (!clean.isEmpty() && p.timestamp() == clean.getLast().timestamp()) {
                clean.set(clean.size() - 1, p);
            } else {
                clean.add(p);
            }
        }
        if (clean.size() < 2) {
            return clean;
        }
        List<MousePoint> out = new ArrayList<>();
        long start = clean.getFirst().timestamp();
        long end = clean.getLast().timestamp();
        int j = 0;
        for (long t = start; t <= end; t += RESAMPLE_MS) {
            while (j < clean.size() - 2 && clean.get(j + 1).timestamp() < t) {
                j++;
            }
            MousePoint a = clean.get(j);
            MousePoint b = clean.get(j + 1);
            double f = b.timestamp() == a.timestamp() ? 1 : (double) (t - a.timestamp()) / (b.timestamp() - a.timestamp());
            f = Math.max(0, Math.min(1, f));
            out.add(new MousePoint(t, a.x() + f * (b.x() - a.x()), a.y() + f * (b.y() - a.y())));
        }
        return out;
    }

    // Yeniden örneklenmiş ardışık noktalar arası hız (px/ms)
    static double[] speeds(List<MousePoint> resampled) {
        double[] speeds = new double[Math.max(0, resampled.size() - 1)];
        for (int i = 1; i < resampled.size(); i++) {
            MousePoint a = resampled.get(i - 1);
            MousePoint b = resampled.get(i);
            speeds[i - 1] = a.distanceTo(b) / Math.max(1, b.timestamp() - a.timestamp());
        }
        return speeds;
    }

    // 3 örnekli kayan ortalama (uçlarda mevcut komşular)
    static double[] smooth(double[] values) {
        double[] out = new double[values.length];
        for (int i = 0; i < values.length; i++) {
            int from = Math.max(0, i - 1);
            int to = Math.min(values.length - 1, i + 1);
            double sum = 0;
            for (int k = from; k <= to; k++) {
                sum += values[k];
            }
            out[i] = sum / (to - from + 1);
        }
        return out;
    }

    static double max(double[] values) {
        return Arrays.stream(values).max().orElse(0);
    }

    /**
     * Alt hareket sayısı: düzeltilmiş hız profilinin tepeleri. Bir tepe, hareketin en yüksek hızının en az
     * %{@code 100 × PEAK_SHARE}'i olmalı ve önceki sayılan tepeyle arasında hız ikisinin küçüğünün
     * %{@code 100 × VALLEY_SHARE}'ine inmiş olmalı (aksi hâlde aynı hareketin parçası). Tek ve dümdüz bir hareket 1;
     * hiç hareket yoksa 0.
     */
    static int submovements(double[] smoothedSpeeds) {
        double peak = max(smoothedSpeeds);
        if (peak < REST_SPEED) {
            return 0;
        }
        int count = 0;
        double lastPeak = -1;
        double valley = Double.POSITIVE_INFINITY;
        for (int i = 0; i < smoothedSpeeds.length; i++) {
            double s = smoothedSpeeds[i];
            valley = Math.min(valley, s);
            boolean rising = i == 0 || s >= smoothedSpeeds[i - 1];
            boolean falling = i == smoothedSpeeds.length - 1 || s > smoothedSpeeds[i + 1];
            if (!rising || !falling || s < PEAK_SHARE * peak) {
                continue;
            }
            if (lastPeak < 0) {
                count = 1;
                lastPeak = s;
                valley = Double.POSITIVE_INFINITY;
            } else if (valley <= VALLEY_SHARE * Math.min(lastPeak, s)) {
                count++;
                lastPeak = s;
                valley = Double.POSITIVE_INFINITY;
            } else if (s > lastPeak) {
                lastPeak = s;
                valley = Double.POSITIVE_INFINITY;
            }
        }
        return Math.max(count, 1);
    }

    static final double PEAK_SHARE = 0.2;
    static final double VALLEY_SHARE = 0.6;

    /** Noktaların, ilk ile son noktayı birleştiren doğruya uzaklıklarının karekök ortalaması (px). */
    static double chordDeviationRms(List<MousePoint> points) {
        if (points.size() < 3) {
            return 0;
        }
        MousePoint a = points.getFirst();
        MousePoint b = points.getLast();
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double len = Math.hypot(dx, dy);
        double sum = 0;
        for (MousePoint p : points) {
            double d = len == 0 ? a.distanceTo(p) : Math.abs(dy * (p.x() - a.x()) - dx * (p.y() - a.y())) / len;
            sum += d * d;
        }
        return Math.sqrt(sum / points.size());
    }

    // Değişim katsayısı (std / ortalama); ortalama 0 ise 0
    static double cv(double[] values) {
        if (values.length == 0) {
            return 0;
        }
        double mean = Arrays.stream(values).average().orElse(0);
        if (mean == 0) {
            return 0;
        }
        double sum = 0;
        for (double v : values) {
            sum += (v - mean) * (v - mean);
        }
        return Math.sqrt(sum / values.length) / mean;
    }

    static double median(List<? extends Number> values) {
        if (values.isEmpty()) {
            return 0;
        }
        double[] sorted = values.stream().mapToDouble(Number::doubleValue).sorted().toArray();
        int mid = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
    }
}
