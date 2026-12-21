package neuralid.backend.service.publicstats;

import neuralid.backend.service.publicstats.PublicStats.DataSource;
import neuralid.backend.service.publicstats.PublicStats.Decisions;
import neuralid.backend.service.publicstats.PublicStats.Group;
import neuralid.backend.service.publicstats.PublicStats.GroupKind;
import neuralid.backend.service.publicstats.PublicStats.RiskHistogram;
import neuralid.backend.service.publicstats.PublicStats.Segment;
import neuralid.backend.service.publicstats.PublicStats.SegmentGroup;
import neuralid.backend.service.publicstats.PublicStats.Thresholds;
import neuralid.backend.service.publicstats.PublicStats.Totals;
import neuralid.backend.service.publicstats.PublicStatsRepository.BinRow;
import neuralid.backend.service.publicstats.PublicStatsRepository.GroupRow;
import neuralid.backend.service.publicstats.PublicStatsRepository.SegmentRow;
import neuralid.backend.service.risk.RiskConfig;
import neuralid.backend.service.risk.RiskService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static neuralid.backend.service.publicstats.PublicStats.MIN_GROUP_SIZE;

/**
 * Tanıtım sitesinin istatistikleri. Gizlilik kuralı: {@value PublicStats#MIN_GROUP_SIZE} kişiden azından
 * oluşan grup sayısıyla birlikte gizlenir (kişi = klavyedeki kişi). Toplam kişi sayısı bunun altındaysa
 * hiçbir sayı dönmez.
 */
@Service
public class PublicStatsService {

    static final int BIN_WIDTH = 100;
    static final int MAX_RISK = 1000;
    static final int BIN_COUNT = MAX_RISK / BIN_WIDTH;

    private final PublicStatsRepository repository;
    private final RiskService riskService;

    public PublicStatsService(PublicStatsRepository repository, RiskService riskService) {
        this.repository = repository;
        this.riskService = riskService;
    }

    // Tek okuma işlemi: dört sorgu aynı anlık görüntüyü görsün
    @Transactional(readOnly = true)
    public PublicStats stats() {
        RiskConfig config = riskService.config();
        Thresholds thresholds = new Thresholds(config.risk().stepUpAt(), config.risk().blockAt(),
                config.verificationThreshold());
        RiskHistogram histogram = new RiskHistogram(BIN_WIDTH, BIN_COUNT, MAX_RISK);
        Instant now = Instant.now();

        PublicStatsRepository.Totals totals = repository.totals();
        DataSource source = dataSource(totals);
        if (totals.people() < MIN_GROUP_SIZE) {
            return new PublicStats(source, now, MIN_GROUP_SIZE, false, null, thresholds, histogram,
                    List.of(Group.suppressed(GroupKind.GENUINE), Group.suppressed(GroupKind.ATTACKER)), List.of());
        }
        return new PublicStats(source, now, MIN_GROUP_SIZE, true,
                new Totals(totals.people(), totals.sessions(), totals.assessed()),
                thresholds, histogram, groups(), segments());
    }

    static DataSource dataSource(PublicStatsRepository.Totals totals) {
        if (totals.syntheticSessions() == 0) {
            return DataSource.REAL;
        }
        return totals.syntheticSessions() == totals.sessions() ? DataSource.SYNTHETIC : DataSource.MIXED;
    }

    private List<Group> groups() {
        Map<Boolean, GroupRow> rows = new LinkedHashMap<>();
        repository.groups().forEach(row -> rows.put(row.genuine(), row));
        Map<Boolean, int[]> bins = Map.of(true, new int[BIN_COUNT], false, new int[BIN_COUNT]);
        for (BinRow bin : repository.riskBins(BIN_WIDTH, BIN_COUNT)) {
            bins.get(bin.genuine())[bin.bin()] += bin.count();
        }
        List<Group> groups = new ArrayList<>();
        for (GroupKind kind : GroupKind.values()) {
            boolean genuine = kind == GroupKind.GENUINE;
            GroupRow row = rows.get(genuine);
            if (row == null || row.people() < MIN_GROUP_SIZE) {
                groups.add(Group.suppressed(kind));
                continue;
            }
            groups.add(new Group(kind, false, row.people(), row.sessions(),
                    new Decisions(row.allow(), row.stepUp(), row.block()),
                    Arrays.stream(bins.get(genuine)).boxed().toList()));
        }
        return groups;
    }

    private List<Segment> segments() {
        Map<String, Map<Boolean, SegmentRow>> bySegment = new LinkedHashMap<>();
        for (SegmentRow row : repository.segments()) {
            bySegment.computeIfAbsent(row.segment(), s -> new LinkedHashMap<>()).put(row.genuine(), row);
        }
        List<Segment> segments = new ArrayList<>();
        bySegment.forEach((segment, rows) -> {
            List<SegmentGroup> groups = new ArrayList<>();
            for (GroupKind kind : GroupKind.values()) {
                SegmentRow row = rows.get(kind == GroupKind.GENUINE);
                groups.add(row == null || row.people() < MIN_GROUP_SIZE
                        ? SegmentGroup.suppressed(kind)
                        : new SegmentGroup(kind, false, row.people(), row.count(),
                                round(row.meanScore(), 2), round(row.meanRisk(), 0)));
            }
            segments.add(new Segment(segment, groups));
        });
        return segments;
    }

    private static double round(double value, int digits) {
        double scale = Math.pow(10, digits);
        return Math.round(value * scale) / scale;
    }
}
