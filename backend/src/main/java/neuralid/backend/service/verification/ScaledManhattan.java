package neuralid.backend.service.verification;

import java.util.List;

/**
 * Scaled Manhattan doğrulayıcısı (Killourhy &amp; Maxion, 2009).
 * Profil: özellik başına ortalama ve ortalama mutlak sapma (MAD).
 * Skor: özellik başına |x - mean| / mad değerlerinin ortalaması. Düşük skor = profile yakın.
 */
public final class ScaledManhattan {

    // Sabit bir özellikte sapma 0 olur; sıfıra bölmemek için alt sınır.
    public static final double MIN_MAD = 1e-6;

    private ScaledManhattan() {
    }

    public record Stats(double[] means, double[] mads) {
    }

    public static Stats fit(List<double[]> samples) {
        if (samples.isEmpty()) {
            throw new IllegalArgumentException("At least one sample is required");
        }
        int n = samples.getFirst().length;
        for (double[] s : samples) {
            if (s.length != n) {
                throw new IllegalArgumentException("All samples must have the same length");
            }
        }

        double[] means = new double[n];
        for (double[] s : samples) {
            for (int i = 0; i < n; i++) {
                means[i] += s[i];
            }
        }
        for (int i = 0; i < n; i++) {
            means[i] /= samples.size();
        }

        double[] mads = new double[n];
        for (double[] s : samples) {
            for (int i = 0; i < n; i++) {
                mads[i] += Math.abs(s[i] - means[i]);
            }
        }
        for (int i = 0; i < n; i++) {
            mads[i] = Math.max(mads[i] / samples.size(), MIN_MAD);
        }
        return new Stats(means, mads);
    }

    public static double score(double[] x, double[] means, double[] mads) {
        if (x.length != means.length || x.length != mads.length) {
            throw new IllegalArgumentException("Vector, means and mads must have the same length");
        }
        if (x.length == 0) {
            throw new IllegalArgumentException("Cannot score an empty vector");
        }
        double sum = 0;
        for (int i = 0; i < x.length; i++) {
            sum += Math.abs(x[i] - means[i]) / Math.max(mads[i], MIN_MAD);
        }
        return sum / x.length;
    }
}
