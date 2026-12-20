package neuralid.backend.service.risk;

import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.MouseSignals;
import neuralid.backend.service.extraction.SegmentSignals;

import java.util.ArrayList;
import java.util.List;

// Bir segmentte tetiklenen kurallar. Her kural segment başına en çok bir kez puan yazar.
final class PopulationRules {

    private PopulationRules() {
    }

    static List<RiskReason> evaluate(TaskType segment, SegmentSignals signals, RiskProperties.Rules rules) {
        List<RiskReason> fired = new ArrayList<>();

        if (signals.pastedFields().contains(BankField.PASSWORD)) {
            fired.add(RiskReason.rule(segment, RiskRule.PASTE_PASSWORD, rules.pastePassword().points(),
                    "Şifre yazılmadı, yapıştırıldı"));
        }
        if (segment != TaskType.LOGIN && signals.pasteCount() > 0) {
            fired.add(RiskReason.rule(segment, RiskRule.PASTE_IN_TEST, rules.pasteInTest().points(),
                    "Testte yapıştırma yapıldı (" + signals.pasteCount() + " kez)"));
        }

        List<String> botFields = signals.typing().entrySet().stream()
                .filter(e -> isBot(e.getValue(), rules.botTyping()))
                .map(e -> "%s (tuşlar arası ortalama %s ms, değişkenlik %%%s)".formatted(
                        FeatureLabels.field(e.getKey()),
                        FeatureLabels.number(e.getValue().meanMs(), 0),
                        FeatureLabels.number(e.getValue().cv() * 100, 0)))
                .toList();
        if (!botFields.isEmpty()) {
            fired.add(RiskReason.rule(segment, RiskRule.BOT_TYPING, rules.botTyping().points(),
                    "Bot gibi hızlı ya da aşırı düzenli yazma: " + String.join("; ", botFields)));
        }

        MouseSignals mouse = signals.mouse();
        if (mouse != null && isBot(mouse, rules.botMouse())) {
            fired.add(RiskReason.rule(segment, RiskRule.BOT_MOUSE, rules.botMouse().points(),
                    "İnsan dışı fare hareketi: %d harekette yol hatası %s px, hız değişkenliği %%%s".formatted(
                            mouse.movements(),
                            FeatureLabels.number(mouse.pathErrorPx(), 2),
                            FeatureLabels.number(mouse.speedCv() * 100, 0))));
        }

        Long hesitation = signals.passwordHesitationMs();
        if (hesitation != null && hesitation > rules.passwordHesitation().minMs()) {
            fired.add(RiskReason.rule(segment, RiskRule.PASSWORD_HESITATION, rules.passwordHesitation().points(),
                    "Şifreye başlamadan " + FeatureLabels.number(hesitation / 1000.0, 1) + " sn beklendi"));
        }
        return fired;
    }

    // Muhafazakâr: yeterli hareket VE kusursuz yol VE sabit hız
    static boolean isBot(MouseSignals mouse, RiskProperties.BotMouse rule) {
        return mouse.movements() >= rule.minMovements()
                && mouse.pathErrorPx() < rule.maxPathErrorPx()
                && mouse.speedCv() < rule.maxSpeedCv();
    }

    private static boolean isBot(SegmentSignals.Typing typing, RiskProperties.BotTyping rule) {
        return typing.flights() >= rule.minFlights()
                && (typing.meanMs() < rule.maxMeanMs() || typing.cv() < rule.maxCv());
    }
}
