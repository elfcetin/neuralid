package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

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
        @DefaultValue Weights weights,
        @DefaultValue Rules rules,
        @DefaultValue Reasons reasons) {

    // Segmentlerin davranış riskindeki ağırlığı; skorlanmamış segmentin payı diğerlerine dağılır
    public record Weights(@DefaultValue("0.35") double login,
                          @DefaultValue("0.15") double dashboard,
                          @DefaultValue("0.5") double transfer) {

        public double of(TaskType segment) {
            return switch (segment) {
                case LOGIN -> login;
                case DASHBOARD -> dashboard;
                case TRANSFER -> transfer;
                default -> throw new IllegalArgumentException("Not a bank segment: " + segment);
            };
        }
    }

    public record Rules(@DefaultValue PastePassword pastePassword,
                        @DefaultValue PasteIban pasteIban,
                        @DefaultValue BotTyping botTyping,
                        @DefaultValue PasswordHesitation passwordHesitation) {
    }

    public record PastePassword(@DefaultValue("350") int points) {
    }

    public record PasteIban(@DefaultValue("150") int points) {
    }

    // En az minFlights ölçüm varken ortalama < maxMeanMs ya da değişim katsayısı < maxCv
    public record BotTyping(@DefaultValue("400") int points,
                            @DefaultValue("8") int minFlights,
                            @DefaultValue("25") double maxMeanMs,
                            @DefaultValue("0.08") double maxCv) {
    }

    public record PasswordHesitation(@DefaultValue("150") int points, @DefaultValue("5000") long minMs) {
    }

    // Nedenlerde en çok topFeatures özellik; her biri en az minContribution MAD uzakta
    public record Reasons(@DefaultValue("3") int topFeatures, @DefaultValue("2") double minContribution) {
    }

    public RiskProperties {
        if (stepUpAt < 0 || blockAt < stepUpAt) {
            throw new IllegalArgumentException("neuralbank.risk: 0 <= step-up-at <= block-at required");
        }
        if (!(weights.login > 0 && weights.dashboard > 0 && weights.transfer > 0)) {
            throw new IllegalArgumentException("neuralbank.risk.weights must be positive");
        }
        if (rules.pastePassword.points < 0 || rules.pasteIban.points < 0 || rules.botTyping.points < 0
                || rules.passwordHesitation.points < 0) {
            throw new IllegalArgumentException("neuralbank.risk.rules.*.points must not be negative");
        }
    }
}
