package neuralid.backend.service.publicstats;

import com.fasterxml.jackson.annotation.JsonValue;

import java.time.Instant;
import java.util.Locale;
import java.util.List;

/**
 * GET /public/stats cevabı (docs/API.md). Yalnızca toplu ve anonim sayılar; kimlik, ham olay ya da tek
 * kişiye ait değer yok. {@link #MIN_GROUP_SIZE} kişiden az kişiden oluşan her grup suppressed=true ve
 * sayısız döner; toplam kişi sayısı da bunun altındaysa enoughData=false ve totals null.
 */
public record PublicStats(
        DataSource dataSource,
        Instant generatedAt,
        int minGroupSize,
        boolean enoughData,
        Totals totals,
        Thresholds thresholds,
        RiskHistogram riskHistogram,
        List<Group> groups,
        List<Segment> segments) {

    public static final int MIN_GROUP_SIZE = 5;

    // JSON'da küçük harf: "synthetic" | "real" | "mixed"
    public enum DataSource {
        SYNTHETIC, REAL, MIXED;

        @JsonValue
        public String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum GroupKind { GENUINE, ATTACKER }

    public record Totals(int participants, int sessions, int assessedSessions) {
    }

    public record Thresholds(int stepUpAt, int blockAt, double verificationThreshold) {
    }

    // bins[i] = [i × binWidth, (i+1) × binWidth); son kutu üst sınırı (1000) içerir
    public record RiskHistogram(int binWidth, int binCount, int max) {
    }

    /**
     * Kararı olan oturumlar. riskHistogram: kutu başına oturum sayısı; decisions: son kararın dağılımı.
     */
    public record Group(GroupKind group, boolean suppressed, Integer people, Integer sessions,
                        Decisions decisions, List<Integer> riskHistogram) {

        static Group suppressed(GroupKind kind) {
            return new Group(kind, true, null, null, null, null);
        }
    }

    public record Decisions(int allow, int stepUp, int block) {
    }

    // Profil varken skorlanmış segmentler: Scaled Manhattan skoru ve 0–1000 segment riski ortalamaları
    public record Segment(String segment, List<SegmentGroup> groups) {
    }

    public record SegmentGroup(GroupKind group, boolean suppressed, Integer people, Integer assessments,
                               Double meanBehaviorScore, Double meanSegmentRisk) {

        static SegmentGroup suppressed(GroupKind kind) {
            return new SegmentGroup(kind, true, null, null, null, null);
        }
    }
}
