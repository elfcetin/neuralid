package neuralid.backend.service.extraction;

import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.TaskType;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * LOGIN segmenti: kullanıcı adı ({@code user_*}) ve şifre ({@code pwd_*}) alanlarında
 * {@link CodeEntryFeatureExtractor} özellikleri; yalnızca tuş kategorisi ve zamanlama.
 *
 * <p>Olaylar giriş başarılı olana kadar tarayıcıda tamponlanır, yani oturum açılmadan önce oluşur.
 * Bu yüzden sunucu zamanlarına dayanan ortak özellikler (completionTimeMs, firstActionLatencyMs)
 * yoktur. Fare özellikleri vektörde durur ama skora girmez: bkz. {@code ScaledManhattan.isScored}.
 */
@Component
public class LoginFeatureExtractor implements FeatureExtractor {

    @Override
    public TaskType supportedTaskType() {
        return TaskType.LOGIN;
    }

    @Override
    public FeatureVector extract(ExtractionContext context) {
        List<NewInteractionEvent> events = context.categorized();
        FieldEvents fields = FieldEvents.split(events);

        FeatureVector.Builder builder = FeatureVector.builder();
        for (BankField field : List.of(BankField.USERNAME, BankField.PASSWORD)) {
            CodeEntryFeatureExtractor.putFeatures(fields.visits(field), field.prefix(), builder);
        }
        AbstractFeatureExtractor.putMouseFeatures(events, builder);
        return builder
                .put(SegmentFeatures.PASTE_COUNT, SegmentFeatures.pasteCount(events))
                .put(SegmentFeatures.TAB_SWITCH_COUNT, SegmentFeatures.tabSwitchCount(events))
                .build();
    }
}
