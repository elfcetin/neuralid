package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Risk motorunun ayarları ({@code neuralbank.risk.*}). Her kararla birlikte {@code risk_assessment.config}'e
 * yazılır ({@link RiskConfig}). Kural sınırları dahil değildir: ölçüm sınırı aşmalıdır.
 */
@ConfigurationProperties("neuralbank.risk")
public record RiskProperties(
        // Toplam risk bu değere ulaşınca aksiyon
        @DefaultValue("500") int stepUpAt,
        @DefaultValue("800") int blockAt,
        // true: toplam risk oturum içinde düşmez (önceki en yüksek değer korunur)
        @DefaultValue("true") boolean monotonic,
        // Segmentlerin davranış riskindeki ağırlığı (neuralbank.risk.weights.<SEGMENT>); skorlanmamış
        // segmentin payı diğerlerine dağılır. LOGIN ve bataryadaki her test için tanımlı ve pozitif olmalı,
        // toplamları 1 (BatteryPlan açılışta denetler); bataryada olmayan segmentin değeri ancak 0 olabilir.
        // Tanımsızsa yalnızca LOGIN = 1.
        Map<TaskType, Double> weights,
        @DefaultValue Rules rules,
        @DefaultValue Reasons reasons) {

    public record Rules(@DefaultValue PastePassword pastePassword,
                        @DefaultValue PasteInTest pasteInTest,
                        @DefaultValue BotTyping botTyping,
                        @DefaultValue PasswordHesitation passwordHesitation,
                        @DefaultValue BotMouse botMouse) {
    }

    public record PastePassword(@DefaultValue("350") int points) {
    }

    // LOGIN dışındaki bir testte herhangi bir alana yapıştırma (eski PASTE_IBAN'ın genel hâli)
    public record PasteInTest(@DefaultValue("150") int points) {
    }

    // En az minFlights ölçüm varken ortalama < maxMeanMs ya da değişim katsayısı < maxCv
    public record BotTyping(@DefaultValue("400") int points,
                            @DefaultValue("8") int minFlights,
                            @DefaultValue("25") double maxMeanMs,
                            @DefaultValue("0.08") double maxCv) {
    }

    public record PasswordHesitation(@DefaultValue("150") int points, @DefaultValue("5000") long minMs) {
    }

    /**
     * Fare testinde insan dışı hareket: en az minMovements hareket ölçülmüşken hareketlerin yol hatası medyanı
     * &lt; maxPathErrorPx (neredeyse kusursuz düz yol ya da çizginin tam üstü) VE hız değişkenliği medyanı
     * &lt; maxSpeedCv (sabit hız). İkisi birden gerekir; varsayılanlar bilerek muhafazakâr.
     */
    public record BotMouse(@DefaultValue("400") int points,
                           @DefaultValue("3") int minMovements,
                           @DefaultValue("1.0") double maxPathErrorPx,
                           @DefaultValue("0.1") double maxSpeedCv) {
    }

    // Nedenlerde en çok topFeatures özellik; her biri en az minContribution MAD uzakta
    public record Reasons(@DefaultValue("3") int topFeatures, @DefaultValue("2") double minContribution) {
    }

    public RiskProperties {
        if (stepUpAt < 0 || blockAt < stepUpAt) {
            throw new IllegalArgumentException("neuralbank.risk: 0 <= step-up-at <= block-at required");
        }
        weights = weights == null || weights.isEmpty()
                ? Map.of(TaskType.LOGIN, 1.0) : Collections.unmodifiableMap(new EnumMap<>(weights));
        // 0: bataryada olmayan segment (BatteryPlan bataryadakilerin pozitif olmasını ister)
        if (!weights.values().stream().allMatch(w -> w != null && w >= 0)) {
            throw new IllegalArgumentException("neuralbank.risk.weights must not be negative");
        }
        if (rules.pastePassword.points < 0 || rules.pasteInTest.points < 0 || rules.botTyping.points < 0
                || rules.passwordHesitation.points < 0 || rules.botMouse.points < 0) {
            throw new IllegalArgumentException("neuralbank.risk.rules.*.points must not be negative");
        }
    }

    public double weightOf(TaskType segment) {
        Double weight = weights.get(segment);
        if (weight == null) {
            throw new IllegalArgumentException("No risk weight for segment " + segment);
        }
        return weight;
    }
}
