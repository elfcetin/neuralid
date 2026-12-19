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
    }

    @Test
    void loginAndDuplicatesAreRejectedInTheTestList() {
        Map<TaskType, Double> weights = Map.of(TaskType.LOGIN, 0.5, TaskType.TRANSFER, 0.5);
        assertThrows(IllegalArgumentException.class, () -> plan(List.of(TaskType.LOGIN), weights));
        assertThrows(IllegalArgumentException.class,
                () -> plan(List.of(TaskType.TRANSFER, TaskType.TRANSFER), weights));
    }
}
