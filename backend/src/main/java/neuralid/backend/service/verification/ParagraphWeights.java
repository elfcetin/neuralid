package neuralid.backend.service.verification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * PARAGRAPH skorunda özellik gruplarının ağırlıkları ({@code neuralid.verification.paragraph-groups.*},
 * application.properties; kodda varsayılan yok). Bir grubun ağırlığı içindeki özellik sayısından bağımsızdır:
 * grup içinde özellikler eşit pay alır. Oturumda ya da profilde değeri olmayan (eksik) özellik sayılmaz; hiç
 * özelliği kalmayan grubun ağırlığı diğer gruplara orantılı dağılır (yeniden normalize). Toplam 1 olmalı.
 * Gruplar: {@link ParagraphGroup}.
 */
@ConfigurationProperties("neuralid.verification.paragraph-groups")
public record ParagraphWeights(double transitions, double errors, double dwell, double rhythm, double pauses) {

    public ParagraphWeights {
        double[] all = {transitions, errors, dwell, rhythm, pauses};
        double sum = 0;
        for (double w : all) {
            if (!(w >= 0) || Double.isInfinite(w)) {
                throw new IllegalArgumentException("neuralid.verification.paragraph-groups.* must not be negative");
            }
            sum += w;
        }
        if (Math.abs(sum - 1.0) > 1e-6) {
            throw new IllegalArgumentException(
                    "neuralid.verification.paragraph-groups.* must sum to 1 (was " + sum + ")");
        }
    }

    public double of(ParagraphGroup group) {
        return switch (group) {
            case TRANSITIONS -> transitions;
            case ERRORS -> errors;
            case DWELL -> dwell;
            case RHYTHM -> rhythm;
            case PAUSES -> pauses;
        };
    }
}
