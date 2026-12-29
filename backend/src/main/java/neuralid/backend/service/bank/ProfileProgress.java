package neuralid.backend.service.bank;

import neuralid.backend.db.TaskType;

import java.util.List;

/**
 * Oturum sonunda katılımcıya gösterilen profil ilerlemesi; yalnızca hesabın kendi bilgisi. Sayım profil
 * kuralıyla aynıdır: yalnızca hesap sahibinin kendi yaptığı COLLECTION oturumları (demo ve başkasının
 * oturumları sayılmaz).
 *
 * @param completedSessions profile giren oturum sayısı: atlanamayan testlerin en azı, en fazla requiredSessions
 * @param requiredSessions  gereken oturum ({@code neuralid.verification.enroll-sessions})
 * @param profileReady      atlanamayan her testin profili var
 * @param completedNow      profil bu oturumla tamamlandı
 * @param incompleteTests   en ileri zorunlu testin gerisinde kalan testler (ör. bir oturumda atlanan Stroop)
 */
public record ProfileProgress(int completedSessions, int requiredSessions, boolean profileReady,
                              boolean completedNow, List<TestProgress> incompleteTests) {

    /**
     * @param completedSessions bu test için profile giren oturum
     * @param skippedThisSession test bu oturumda atlandı (renk görme güçlüğü)
     */
    public record TestProgress(TaskType test, int completedSessions, boolean skippedThisSession) {
    }
}
