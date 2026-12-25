package com.aifactory.service.rag;

import com.aifactory.domain.rag.RagIndex;
import com.aifactory.domain.rag.RagIndexStatus;
import com.aifactory.repository.rag.RagIndexRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RagIndexRecovery {

    private static final Logger LOGGER = LoggerFactory.getLogger(RagIndexRecovery.class);

    private final RagIndexRepository indexRepository;
    private final RagIndexWorker worker;

    public RagIndexRecovery(RagIndexRepository indexRepository, RagIndexWorker worker) {
        this.indexRepository = indexRepository;
        this.worker = worker;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverPendingIndexes() {
        List<RagIndex> interrupted = indexRepository.findAllByStatusOrderByCreatedAtAsc(RagIndexStatus.RUNNING);
        for (RagIndex index : interrupted) {
            index.markFailed("Le serveur a redémarré pendant l'indexation. Relancez l'index.");
        }
        if (!interrupted.isEmpty()) {
            indexRepository.saveAll(interrupted);
            LOGGER.warn("Marked {} interrupted RAG indexes as FAILED after restart.", interrupted.size());
        }

        List<RagIndex> queued = indexRepository.findAllByStatusOrderByCreatedAtAsc(RagIndexStatus.QUEUED);
        for (RagIndex index : queued) {
            try {
                worker.execute(index.getId());
            } catch (TaskRejectedException exception) {
                index.markFailed("La file locale d'indexation RAG est saturée après redémarrage.");
                indexRepository.save(index);
            }
        }
        if (!queued.isEmpty()) {
            LOGGER.info("Resubmitted {} queued RAG indexes after startup.", queued.size());
        }
    }
}
