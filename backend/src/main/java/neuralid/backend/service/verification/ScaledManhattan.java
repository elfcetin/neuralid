package neuralid.backend.service.verification;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.FeatureVector;
import neuralid.backend.service.extraction.SliderFeatureExtractor;
import neuralid.backend.service.extraction.StroopFeatureExtractor;
import neuralid.backend.service.extraction.TargetFeatureExtractor;
import neuralid.backend.service.extraction.TraceFeatureExtractor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Scaled Manhattan doğrulayıcısı (Killourhy &amp; Maxion, 2009), az kayıt oturumu için
 * sağlamlaştırılmış hâliyle.
 * <p>
 * Profil: özellik başına ortalama ve ortalama mutlak sapma (MAD), {@link #fit} ile.
 * Skor: skorlanan özelliklerin ({@link #isScored}) katkısı
 * {@code min(|x - mean| / madEff, MAX_FEATURE_CONTRIBUTION)}; önce her form alanının
 * ({@link BankField} öneki; öneksizler "ortak" grubu) kendi ortalaması, sonra alanların ortalaması alınır.
 * Düşük skor = profile yakın.
 * <p>
 * Neden alan bazında: TRANSFER'de özelliklerin ~50'si açıklama alanından gelir; düz ortalamada skoru
 * o alan belirlerdi. Skorlanan özelliği olmayan alan ortalamaya girmez. Alan öneki olmayan görevlerde
 * (DASHBOARD, eski tipler) tek grup vardır ve sonuç düz ortalamadır.
 * <p>
 * Neden sağlamlaştırma: profil yalnızca K (varsayılan 3) oturumdan çıkar. Bu kadar az örnekte
 * MAD sıkça sıfıra yakın olur; özellikle sayım özellikleri (ör. pauseCount) üç oturumda da aynı
 * çıkabilir. Ham MAD ile böyle bir özellikte tek bir fark bile (|3 - 1| / 1e-6) skoru milyonlara
 * çıkarır ve gerçek kullanıcı reddedilir. Bunu iki şey önler:
 * <ol>
 *   <li><b>Sapma tabanı</b> ({@link #effectiveMad}): {@code madEff = max(mad, RELATIVE_MAD_FLOOR * |mean|,
 *       taban)}; taban sayım özelliklerinde {@link #COUNT_MAD_FLOOR}, milisaniye özelliklerinde
 *       {@link #MS_MAD_FLOOR}, diğerlerinde {@link #CONTINUOUS_MAD_FLOOR}.</li>
 *   <li><b>Katkı üst sınırı</b> ({@link #MAX_FEATURE_CONTRIBUTION}): tek bir özellik skoru tek
 *       başına ele geçiremez; ret kararı birden fazla özellikteki sapmadan gelmek zorunda kalır.</li>
 * </ol>
 * Skordan çıkarılan özellikler ({@link #isScored}) vektörde ve profilde kalır; yalnızca skora
 * girmez. Böylece kural değişse de mevcut profiller geçerli kalır.
 * <p>
 * Sabitler bilerek kodda (application.properties'te değil): eşikten farklı olarak bunlar
 * algoritmanın parçası; değiştirmek skor ölçeğini değiştirir ve eşiğin yeniden kalibre
 * edilmesini gerektirir.
 */
public final class ScaledManhattan {

    /**
     * Profilde saklanan MAD'in alt sınırı (sıfıra bölmeyi önler). Skorda asıl taban
     * {@link #effectiveMad}'dir; bu değer yalnızca saklanan veriyi tanımlı tutar.
     */
    public static final double MIN_MAD = 1e-6;

    /**
     * Göreli taban: sapma ortalamanın %10'undan küçük sayılmaz. Az örnekte gözlenen sapma gerçek
     * oturumlar arası değişkenliği olduğundan küçük tahmin eder; birkaç yüz ms'lik bir süre
     * özelliğinde %10'luk oynama doğal kabul edilir.
     */
    public static final double RELATIVE_MAD_FLOOR = 0.1;

    /**
     * Sayım özellikleri için mutlak taban: bir sayımda ±1 en küçük olası farktır ve tek başına
     * en fazla 1 puan katkı yapmalıdır.
     */
    public static final double COUNT_MAD_FLOOR = 1.0;

    /**
     * Sürekli özellikler için mutlak taban: ortalaması ~0 olan ve kayıtta hiç değişmeyen bir
     * özelliğin (ör. 0 olan bir oran) göreli tabanı da 0 olur; bu durumda sıfıra bölmeyi önler.
     */
    public static final double CONTINUOUS_MAD_FLOOR = 1e-3;

    /**
     * Milisaniye özellikleri ({@link FeatureVector#isMillisecondFeature}) için mutlak taban.
     * Ortalaması ~0 olan süreler (ör. tuşlar üst üste basılınca negatife inen flight_a_b) göreli
     * tabandan da sıfıra yakın bir sapma alır; 3 kayıt oturumunda effMAD birkaç ms'e inebilir ve
     * 100 ms'lik doğal bir duraksama tavana vurur. 20 ms bir insanın tuş zamanlamasındaki
     * oturumdan oturuma olağan oynamanın altındadır.
     */
    public static final double MS_MAD_FLOOR = 20.0;

    /**
     * Hiçbir görev tipinde skora girmeyen özellikler. meanHesitationMs gerçek verinin büyük
     * kısmında firstActionLatencyMs ile aynı değeri alıyor (tek uzun duraksama ilk eylemden
     * önceki olduğunda), yani aynı sapmayı iki kez sayıyor. backtrackingFrequency
     * writingDeletingRatio'yla aynı silme davranışını ölçüyor.
     */
    public static final Set<String> UNSCORED_FEATURES = Set.of(
            AbstractFeatureExtractor.MEAN_HESITATION_MS,
            AbstractFeatureExtractor.BACKTRACKING_FREQUENCY);

    /**
     * Yazma görevlerinde (TYPING, CODE_ENTRY, LOGIN) skora girmeyen fare özellikleri: bu görevlerde fare
     * kullanımı tesadüfi (dokunulmayabilir de) ve kayıtta dar çıkan aralık gerçek kişiyi reddettiriyordu.
     */
    public static final Set<String> MOUSE_FEATURES = Set.of(
            AbstractFeatureExtractor.MOUSE_SPEED_MEAN,
            AbstractFeatureExtractor.MOUSE_SPEED_STD,
            AbstractFeatureExtractor.MOUSE_STRAIGHTNESS_MEAN);

    private static final Set<TaskType> TYPING_TASKS =
            Set.of(TaskType.TYPING, TaskType.CODE_ENTRY, TaskType.LOGIN, TaskType.PARAGRAPH, TaskType.DIGIT_CODE);

    // Yalnızca alan önekli özellikleri skorlanan segmentler (LOGIN: user_/pwd_, PARAGRAPH: para_, DIGIT_CODE: code_)
    private static final Set<TaskType> FIELD_ONLY_TASKS = Set.of(TaskType.LOGIN, TaskType.PARAGRAPH, TaskType.DIGIT_CODE);

    /**
     * Kendi önekiyle ölçülen testler (fare testleri ve Stroop): yalnızca testin kendi önekli özellikleri
     * skorlanır; vektöre başka bir özellik girse de skora girmez. Bu önekler başka segmentlerde de skora girmez.
     */
    private static final Map<TaskType, String> MOUSE_TEST_PREFIXES = Map.of(
            TaskType.MOUSE_TARGET, TargetFeatureExtractor.PREFIX,
            TaskType.MOUSE_SLIDER, SliderFeatureExtractor.PREFIX,
            TaskType.MOUSE_TRACE, TraceFeatureExtractor.PREFIX,
            TaskType.STROOP, StroopFeatureExtractor.PREFIX);

    /**
     * Bir özelliğin skora katkısının üst sınırı (MAD cinsinden). Eşik 3.0 civarındayken 10,
     * tek bir aşırı özelliğin ortalamayı belirgin yükseltmesine izin verir ama skoru tek başına
     * belirleyemez.
     */
    public static final double MAX_FEATURE_CONTRIBUTION = 10.0;

    private ScaledManhattan() {
    }

    public record Stats(double[] means, double[] mads) {
    }

    // Profil: özellik başına ortalama ve MAD (MIN_MAD alt sınırıyla). Tabanlar burada değil
    // skorda uygulanır; böylece saklanan profil ham istatistik olarak kalır.
    public static Stats fit(List<double[]> samples) {
        return fit(samples, 1);
    }

    /**
     * {@code minPresent}: bir özelliğin profile girmesi için değeri olan (NaN olmayan) en az oturum sayısı; daha
     * azında ortalama NaN olur ve özellik skora girmez (güvenilmez profil ölçümü, algo-v2 Parça C, "A").
     */
    public static Stats fit(List<double[]> samples, int minPresent) {
        if (samples.isEmpty()) {
            throw new IllegalArgumentException("At least one sample is required");
        }
        int n = samples.getFirst().length;
        for (double[] s : samples) {
            if (s.length != n) {
                throw new IllegalArgumentException("All samples must have the same length");
            }
        }

        // Profil oturum sayısından fazlası istenemez (ör. K = 1)
        int required = Math.min(Math.max(1, minPresent), samples.size());
        // Eksik değerler (NaN, FeatureVector.MAY_BE_MISSING) atlanır: ortalama ve MAD yalnızca değeri olan
        // oturumlardan. Hiçbirinde değer yoksa ortalama NaN (skorda özellik atlanır), MAD MIN_MAD.
        double[] means = new double[n];
        int[] present = new int[n];
        for (double[] s : samples) {
            for (int i = 0; i < n; i++) {
                if (!Double.isNaN(s[i])) {
                    means[i] += s[i];
                    present[i]++;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            means[i] = present[i] == 0 || present[i] < required ? Double.NaN : means[i] / present[i];
        }

        double[] mads = new double[n];
        for (double[] s : samples) {
            for (int i = 0; i < n; i++) {
                if (!Double.isNaN(s[i])) {
                    mads[i] += Math.abs(s[i] - means[i]);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            mads[i] = present[i] == 0 || Double.isNaN(means[i]) ? MIN_MAD : Math.max(mads[i] / present[i], MIN_MAD);
        }
        return new Stats(means, mads);
    }

    /**
     * Kişi-içi sapmayı kişiler arası tipik sapmayla harmanlar (shrinkage, "B"):
     * {@code sqrt((n·mad² + k·pop²) / (n + k))}; k sözde-oturum sayısı. k ≤ 0 ya da pop NaN ise mad olduğu gibi.
     */
    public static double[] shrink(double[] mads, double[] population, int n, int k) {
        if (k <= 0 || population == null) {
            return mads;
        }
        double[] result = mads.clone();
        for (int i = 0; i < mads.length; i++) {
            double p = population[i];
            if (!Double.isNaN(p)) {
                result[i] = Math.sqrt((n * mads[i] * mads[i] + k * p * p) / (n + k));
            }
        }
        return result;
    }

    public static boolean isScored(TaskType taskType, String featureName) {
        if (UNSCORED_FEATURES.contains(featureName)) {
            return false;
        }
        // PARAGRAPH: yalnızca bir skor grubu olan paragraf alanı özellikleri (ParagraphGroup)
        if (taskType == TaskType.PARAGRAPH) {
            return ParagraphGroup.of(featureName) != null;
        }
        String mousePrefix = MOUSE_TEST_PREFIXES.get(taskType);
        if (mousePrefix != null) {
            return featureName.startsWith(mousePrefix);
        }
        // Klavye segmentlerinde fare testi özellikleri skora girmez
        if (MOUSE_TEST_PREFIXES.values().stream().anyMatch(featureName::startsWith)) {
            return false;
        }
        // LOGIN (user_, pwd_) ve PARAGRAPH (para_): yalnızca alan özellikleri. Ortak özellikler (yapıştırma,
        // sekme sayısı) neredeyse hep 0'dır; ayrı bir grup olarak ortalamaya girseler alanların sapmasını
        // bastırırlardı.
        if (FIELD_ONLY_TASKS.contains(taskType) && BankField.ofFeature(featureName) == null) {
            return false;
        }
        return !(TYPING_TASKS.contains(taskType) && MOUSE_FEATURES.contains(featureName));
    }

    // Skorlanan ve değeri (oturumda ve profilde) olan özellik
    private static boolean counts(TaskType taskType, String name, double x, double mean) {
        return isScored(taskType, name) && !Double.isNaN(x) && !Double.isNaN(mean);
    }

    public static double effectiveMad(String featureName, double mean, double mad) {
        double absoluteFloor;
        if (FeatureVector.isCountFeature(featureName)) {
            absoluteFloor = COUNT_MAD_FLOOR;
        } else if (FeatureVector.isMillisecondFeature(featureName)) {
            absoluteFloor = MS_MAD_FLOOR;
        } else {
            absoluteFloor = CONTINUOUS_MAD_FLOOR;
        }
        return Math.max(mad, Math.max(RELATIVE_MAD_FLOOR * Math.abs(mean), absoluteFloor));
    }

    public static double contribution(String featureName, double x, double mean, double mad) {
        return Math.min(Math.abs(x - mean) / effectiveMad(featureName, mean, mad), MAX_FEATURE_CONTRIBUTION);
    }

    /**
     * Skorlanan bir özelliğin skora etkisi.
     *
     * @param contribution MAD cinsinden uzaklık, [0, {@link #MAX_FEATURE_CONTRIBUTION}]
     * @param share        skora eklediği pay; tüm payların toplamı skordur
     */
    public record Contribution(String feature, double value, double mean, double contribution, double share) {
    }

    public static double score(TaskType taskType, String[] names, double[] x, double[] means, double[] mads) {
        return score(contributions(taskType, names, x, means, mads));
    }

    public static double score(TaskType taskType, String[] names, double[] x, double[] means, double[] mads,
                               ParagraphWeights paragraphWeights) {
        return score(contributions(taskType, names, x, means, mads, paragraphWeights));
    }

    public static double score(List<Contribution> contributions) {
        return contributions.stream().mapToDouble(Contribution::share).sum();
    }

    // Skorlanan özellikler, vektördeki sırayla. PARAGRAPH grup ağırlığı ister: diğer imzayı kullanın.
    public static List<Contribution> contributions(TaskType taskType, String[] names, double[] x,
                                                   double[] means, double[] mads) {
        return contributions(taskType, names, x, means, mads, null);
    }

    /**
     * PARAGRAPH'ta grup ağırlıklı ({@link ParagraphGroup}, {@link ParagraphWeights}): özelliğin payı
     * {@code katkı / gruptaki sayılan özellik sayısı · grup ağırlığı / sayılan özelliği olan grupların ağırlık
     * toplamı}. Diğer görevlerde alan bazında eşit (paragraphWeights kullanılmaz).
     */
    public static List<Contribution> contributions(TaskType taskType, String[] names, double[] x,
                                                   double[] means, double[] mads, ParagraphWeights paragraphWeights) {
        if (taskType == TaskType.PARAGRAPH) {
            if (paragraphWeights == null) {
                throw new IllegalArgumentException("PARAGRAPH scoring needs paragraph group weights");
            }
            return groupContributions(taskType, names, x, means, mads, paragraphWeights);
        }
        if (x.length != names.length || x.length != means.length || x.length != mads.length) {
            throw new IllegalArgumentException("Names, vector, means and mads must have the same length");
        }
        if (x.length == 0) {
            throw new IllegalArgumentException("Cannot score an empty vector");
        }
        // Alan → skorlanan özellik sayısı; null anahtar = ortak özellikler. Eksik özellik (oturumda ya da profilde
        // NaN) sayılmaz: katkısı yoktur ve alanındaki diğerlerinin payı büyür (ağırlık yeniden normalize edilir).
        Map<BankField, Integer> sizes = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            if (counts(taskType, names[i], x[i], means[i])) {
                sizes.merge(BankField.ofFeature(names[i]), 1, Integer::sum);
            }
        }
        if (sizes.isEmpty()) {
            throw new IllegalArgumentException("No scored features for " + taskType);
        }
        List<Contribution> result = new ArrayList<>();
        for (int i = 0; i < x.length; i++) {
            if (counts(taskType, names[i], x[i], means[i])) {
                double c = contribution(names[i], x[i], means[i], mads[i]);
                int fieldSize = sizes.get(BankField.ofFeature(names[i]));
                result.add(new Contribution(names[i], x[i], means[i], c, c / fieldSize / sizes.size()));
            }
        }
        return result;
    }

    private static List<Contribution> groupContributions(TaskType taskType, String[] names, double[] x,
                                                         double[] means, double[] mads, ParagraphWeights weights) {
        if (x.length != names.length || x.length != means.length || x.length != mads.length) {
            throw new IllegalArgumentException("Names, vector, means and mads must have the same length");
        }
        Map<ParagraphGroup, Integer> sizes = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            if (counts(taskType, names[i], x[i], means[i])) {
                sizes.merge(ParagraphGroup.of(names[i]), 1, Integer::sum);
            }
        }
        double weightSum = sizes.keySet().stream().mapToDouble(weights::of).sum();
        if (sizes.isEmpty() || !(weightSum > 0)) {
            throw new IllegalArgumentException("No scored features for " + taskType);
        }
        List<Contribution> result = new ArrayList<>();
        for (int i = 0; i < x.length; i++) {
            if (counts(taskType, names[i], x[i], means[i])) {
                ParagraphGroup group = ParagraphGroup.of(names[i]);
                double c = contribution(names[i], x[i], means[i], mads[i]);
                result.add(new Contribution(names[i], x[i], means[i], c,
                        c / sizes.get(group) * weights.of(group) / weightSum));
            }
        }
        return result;
    }
}
