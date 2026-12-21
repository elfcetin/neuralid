package neuralid.backend.service.risk;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Kritik anomali katmanı ({@code neuralbank.risk.critical.*}, algo-v2 Parça C). Her güvenilir özellik için
 * robust z = (x − profil medyanı) / (1.4826 · profil MAD'i, tabanlı) hesaplanır ve seviyelere ayrılır; bağımsız
 * anomali sayıları kurallara girer. {@code enforce=false} (varsayılan, gölge mod): sonuç hesaplanır ve analist
 * panelinde görünür, ama risk ve karar değişmez.
 */
@ConfigurationProperties("neuralbank.risk.critical")
public record CriticalProperties(
        @DefaultValue("false") boolean enforce,
        @DefaultValue Levels levels,
        @DefaultValue Rules rules,
        @DefaultValue Reliability reliability,
        @DefaultValue Mouse mouse,
        // finalRisk = max(ağırlıklı risk, önceki risk, bu taban)
        @DefaultValue("750") int highRiskFloor,
        @DefaultValue("900") int blockFloor) {

    // |z| bu değerlere ulaşınca: hafif, orta, ciddi, kritik
    public record Levels(@DefaultValue("2") double mild, @DefaultValue("3") double moderate,
                         @DefaultValue("4") double serious, @DefaultValue("6") double critical) {
    }

    /**
     * Klavye/görev anomalileri (fare testleri hariç) oturum boyunca bağımsız ölçüm ailesi başına bir kez sayılır.
     * 0 kuralı kapatır.
     */
    public record Rules(@DefaultValue("3") int seriousForHighRisk,
                        @DefaultValue("2") int criticalForBlock,
                        @DefaultValue("5") int moderateForHighRisk,
                        // Güvenilir bir harf çiftinde tekrarlanan (medyanı kayan) kritik sapma → en az HIGH_RISK
                        @DefaultValue("true") boolean extremePairHighRisk,
                        // Harf geçişlerinde ve hata profilinde aynı anda ciddi uyumsuzluk → BLOCK
                        @DefaultValue("true") boolean transitionsAndErrorsBlock) {
    }

    /**
     * @param minProfileSessions   segment profili bundan az oturumdan kurulduysa INSUFFICIENT_DATA
     * @param minProfileValues     bir özelliğin z'si için profilde değeri olan en az oturum
     * @param minPairSamples       harf çiftinin oturumdaki en az örneği (ddCount_); azsa z hesaplanmaz
     * @param minFeatures          segmentte z'si hesaplanan en az özellik; azsa INSUFFICIENT_DATA
     * @param minRelativeDifference anomali için |x − medyan| ≥ bu oran · |medyan| (ve mutlak taban) gerekir
     * @param oneOffMaxLevel       tek bir gecikmenin sürükleyebildiği özelliklerin (duraksama, toplam süre,
     *                             std, en büyük değer…) en yüksek seviyesi
     */
    public record Reliability(@DefaultValue("4") int minProfileSessions,
                              @DefaultValue("3") int minProfileValues,
                              @DefaultValue("5") int minPairSamples,
                              @DefaultValue("3") int minFeatures,
                              @DefaultValue("0.15") double minRelativeDifference,
                              @DefaultValue("MODERATE") AnomalyLevel oneOffMaxLevel) {
    }

    /**
     * Fare testleri (hedef, kaydırıcı, iz) ayrı ve daha temkinli: seviyeler levelScale ile büyütülür, sayılar
     * klavye kurallarına girmez, tek başlarına en fazla HIGH_RISK verir.
     */
    public record Mouse(@DefaultValue("1.5") double levelScale,
                        @DefaultValue("2") int criticalForHighRisk) {
    }

    public CriticalProperties {
        if (!(levels.mild > 0 && levels.mild <= levels.moderate && levels.moderate <= levels.serious
                && levels.serious <= levels.critical)) {
            throw new IllegalArgumentException("neuralbank.risk.critical.levels: 0 < mild <= moderate <= serious <= critical");
        }
        if (highRiskFloor < 0 || blockFloor < highRiskFloor || blockFloor > RiskEngine.MAX_RISK) {
            throw new IllegalArgumentException("neuralbank.risk.critical: 0 <= high-risk-floor <= block-floor <= 1000");
        }
        if (mouse.levelScale < 1) {
            throw new IllegalArgumentException("neuralbank.risk.critical.mouse.level-scale must be >= 1");
        }
    }

    public static CriticalProperties defaults() {
        return new CriticalProperties(false, new Levels(2, 3, 4, 6), new Rules(3, 2, 5, true, true),
                new Reliability(4, 3, 5, 3, 0.15, AnomalyLevel.MODERATE), new Mouse(1.5, 2), 750, 900);
    }

    public CriticalProperties withEnforce(boolean value) {
        return new CriticalProperties(value, levels, rules, reliability, mouse, highRiskFloor, blockFloor);
    }

    AnomalyLevel level(double absZ, boolean mouseTest) {
        double s = mouseTest ? mouse.levelScale : 1;
        if (absZ >= levels.critical * s) {
            return AnomalyLevel.CRITICAL;
        }
        if (absZ >= levels.serious * s) {
            return AnomalyLevel.SERIOUS;
        }
        if (absZ >= levels.moderate * s) {
            return AnomalyLevel.MODERATE;
        }
        return absZ >= levels.mild * s ? AnomalyLevel.MILD : AnomalyLevel.NONE;
    }
}
