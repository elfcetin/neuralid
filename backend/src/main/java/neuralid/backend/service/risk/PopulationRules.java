package neuralid.backend.service.risk;

import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.MouseSignals;
import neuralid.backend.service.extraction.SegmentSignals;

import java.util.ArrayList;
import java.util.List;

// Bir segmentte tetiklenen kurallar. Her kural segment başına en çok bir kez puan yazar.
final class PopulationRules {

    private static final ContentLanguage EN = ContentLanguage.EN;

    private PopulationRules() {
    }

    static List<RiskReason> evaluate(TaskType segment, SegmentSignals signals, RiskProperties.Rules rules) {
        List<RiskReason> fired = new ArrayList<>();

        if (signals.pastedFields().contains(BankField.PASSWORD)) {
            fired.add(RiskReason.rule(segment, RiskRule.PASTE_PASSWORD, rules.pastePassword().points(),
                    "Şifre yazılmadı, yapıştırıldı", "The password was pasted, not typed"));
        }
        if (segment != TaskType.LOGIN && signals.pasteCount() > 0) {
            fired.add(RiskReason.rule(segment, RiskRule.PASTE_IN_TEST, rules.pasteInTest().points(),
                    "Testte yapıştırma yapıldı (" + signals.pasteCount() + " kez)",
                    "Text was pasted in the test (" + signals.pasteCount() + (signals.pasteCount() == 1 ? " time)" : " times)")));
        }

        var botTyping = signals.typing().entrySet().stream()
                .filter(e -> isBot(e.getValue(), rules.botTyping()))
                .toList();
        if (!botTyping.isEmpty()) {
            List<String> botFields = botTyping.stream()
                    .map(e -> "%s (tuşlar arası ortalama %s ms, değişkenlik %%%s)".formatted(
                            FeatureLabels.field(e.getKey()),
                            FeatureLabels.number(e.getValue().meanMs(), 0),
                            FeatureLabels.number(e.getValue().cv() * 100, 0)))
                    .toList();
            List<String> botFieldsEn = botTyping.stream()
                    .map(e -> "%s (average %s ms between keys, variability %s%%)".formatted(
                            FeatureLabels.field(e.getKey(), EN),
                            FeatureLabels.number(e.getValue().meanMs(), 0, EN),
                            FeatureLabels.number(e.getValue().cv() * 100, 0, EN)))
                    .toList();
            fired.add(RiskReason.rule(segment, RiskRule.BOT_TYPING, rules.botTyping().points(),
                    "Bot gibi hızlı ya da aşırı düzenli yazma: " + String.join("; ", botFields),
                    "Bot-like fast or overly regular typing: " + String.join("; ", botFieldsEn)));
        }

        MouseSignals mouse = signals.mouse();
        if (mouse != null && isBot(mouse, rules.botMouse())) {
            fired.add(RiskReason.rule(segment, RiskRule.BOT_MOUSE, rules.botMouse().points(),
                    "İnsan dışı fare hareketi: %d harekette yol hatası %s px, hız değişkenliği %%%s".formatted(
                            mouse.movements(),
                            FeatureLabels.number(mouse.pathErrorPx(), 2),
                            FeatureLabels.number(mouse.speedCv() * 100, 0)),
                    "Non-human mouse movement: path error %s px over %d movements, speed variability %s%%".formatted(
                            FeatureLabels.number(mouse.pathErrorPx(), 2, EN),
                            mouse.movements(),
                            FeatureLabels.number(mouse.speedCv() * 100, 0, EN))));
        }

        Long hesitation = signals.passwordHesitationMs();
        if (hesitation != null && hesitation > rules.passwordHesitation().minMs()) {
            fired.add(RiskReason.rule(segment, RiskRule.PASSWORD_HESITATION, rules.passwordHesitation().points(),
                    "Şifreye başlamadan " + FeatureLabels.number(hesitation / 1000.0, 1) + " sn beklendi",
                    "Waited " + FeatureLabels.number(hesitation / 1000.0, 1, EN) + " s before starting the password"));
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
