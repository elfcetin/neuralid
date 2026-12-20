package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static neuralid.backend.service.bank.SegmentCompletionServiceTest.plan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Oturum = LOGIN + testler; ağırlıklar tam bu segmentler için ve toplamları 1
class BatteryPlanTest {

    @Test
    void emptyBatteryIsLoginOnly() {
        BatteryPlan p = plan(List.of(), Map.of(TaskType.LOGIN, 1.0));
        assertEquals(List.of(TaskType.LOGIN), p.segments());
        assertEquals(List.of(), p.tests());
        assertEquals(TaskType.LOGIN, p.next(0));
        assertNull(p.next(1));
    }

    @Test
    void testsFollowLoginInConfiguredOrder() {
        // Motor ve sıra tipe bağlı değil: eski iki tip burada test yerine geçer
        BatteryPlan p = plan(List.of(TaskType.TRANSFER, TaskType.DASHBOARD),
                Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.3, TaskType.DASHBOARD, 0.2));
        assertEquals(List.of(TaskType.LOGIN, TaskType.TRANSFER, TaskType.DASHBOARD), p.segments());
        assertEquals(TaskType.TRANSFER, p.next(1));
        assertEquals(TaskType.DASHBOARD, p.next(2));
        assertNull(p.next(3));
    }

    @Test
    void weightsMustCoverExactlyTheSegmentsAndSumToOne() {
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(), Map.of(TaskType.LOGIN, 0.9)));
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(TaskType.TRANSFER), Map.of(TaskType.LOGIN, 1.0)));
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(), Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.5)));
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(TaskType.TRANSFER), Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.6)));
        // Bataryadaki segmentin ağırlığı 0 olamaz (toplam 1 tutsa da)
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(TaskType.TRANSFER), Map.of(TaskType.LOGIN, 1.0, TaskType.TRANSFER, 0.0)));
    }

    // Varsayılan ayarlardan gelen bir test anahtarı silinemez; bataryada değilse 0'lanır
    @Test
    void weightOfASegmentOutsideTheBatteryMayOnlyBeZero() {
        BatteryPlan p = plan(List.of(TaskType.TRANSFER),
                Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.5, TaskType.PARAGRAPH, 0.0));
        assertEquals(List.of(TaskType.LOGIN, TaskType.TRANSFER), p.segments());
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(TaskType.TRANSFER),
                        Map.of(TaskType.LOGIN, 0.4, TaskType.TRANSFER, 0.5, TaskType.PARAGRAPH, 0.1)));
    }

    @Test
    void loginAndDuplicatesAreRejectedInTheTestList() {
        Map<TaskType, Double> weights = Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.5);
        assertThrows(IllegalArgumentException.class, () -> plan(List.of(TaskType.LOGIN), weights));
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(TaskType.TRANSFER, TaskType.TRANSFER), weights));
    }

    // Renk görme güçlüğü: oturumun sırasından yalnızca STROOP çıkar; diğer testlerin sırası aynı
    @Test
    void stroopCanBeSkippedPerSession() {
        BatteryPlan p = plan(List.of(TaskType.PARAGRAPH, TaskType.STROOP, TaskType.MOUSE_TRACE),
                Map.of(TaskType.LOGIN, 0.4, TaskType.PARAGRAPH, 0.3, TaskType.STROOP, 0.2, TaskType.MOUSE_TRACE, 0.1));
        assertEquals(p.segments(), p.segments(false));
        assertEquals(List.of(TaskType.LOGIN, TaskType.PARAGRAPH, TaskType.MOUSE_TRACE), p.segments(true));
        assertEquals(List.of(TaskType.PARAGRAPH, TaskType.MOUSE_TRACE), p.tests(true));
        assertEquals(TaskType.MOUSE_TRACE, p.next(2, true));
        assertNull(p.next(3, true));
        assertEquals(TaskType.STROOP, p.next(2, false));
        // Bataryada Stroop yoksa atlama bir şey değiştirmez
        BatteryPlan noStroop = plan(List.of(TaskType.TRANSFER), Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.5));
        assertEquals(noStroop.segments(), noStroop.segments(true));
    }
}
