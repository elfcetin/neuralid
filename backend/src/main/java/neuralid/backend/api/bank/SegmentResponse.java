package neuralid.backend.api.bank;

import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskType;

import java.time.Instant;
import java.util.UUID;

/**
 * Açılan segment. sessionId, /logs/sync'teki sessionID'dir. content: testin içeriği (görev satırındaki
 * task.content; PARAGRAPH'ta yazılacak paragraf). İstemci testi bununla gösterir, böylece metnin tek kaynağı
 * sunucudadır. language: içeriğin dili ("tr" / "en"; dilden bağımsız testlerde null, V14). İstemci Stroop
 * kelimelerini ve paragraf talimatını buna göre gösterir. seenBefore: klavyedeki kişi bu testi daha önce bitirdi
 * mi; Stroop alıştırması yalnızca ilk seferde zorunlu, sonra katılımcı isterse yapar.
 */
public record SegmentResponse(UUID sessionId, TaskType segment, Instant startedAt, String content, String language,
                              boolean seenBefore) {

    static SegmentResponse of(TaskSession session) {
        var task = session.getTask();
        return new SegmentResponse(session.getSessionId(), task.getTaskType(), session.getStartedAt().toInstant(),
                task.getContent(), task.getLanguage() == null ? null : task.getLanguage().code(),
                session.isSeenBefore());
    }
}
