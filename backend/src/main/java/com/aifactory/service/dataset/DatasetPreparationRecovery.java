package com.aifactory.service.dataset;

import com.aifactory.domain.dataset.DatasetPreparation;
import com.aifactory.domain.dataset.DatasetPreparationStatus;
import com.aifactory.repository.dataset.DatasetPreparationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DatasetPreparationRecovery {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatasetPreparationRecovery.class);

    private final DatasetPreparationRepository preparationRepository;
    private final DatasetPreparationWorker worker;

    public DatasetPreparationRecovery(
            DatasetPreparationRepository preparationRepository,
            DatasetPreparationWorker worker
    ) {
        this.preparationRepository = preparationRepository;
        this.worker = worker;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverPendingPreparations() {
        List<DatasetPreparation> interrupted = preparationRepository
                .findAllByStatusOrderByCreatedAtAsc(DatasetPreparationStatus.RUNNING);
        for (DatasetPreparation preparation : interrupted) {
            preparation.markFailed("Le serveur a redémarré pendant la préparation. Relancez l'opération.");
        }
        if (!interrupted.isEmpty()) {
            preparationRepository.saveAll(interrupted);
            LOGGER.warn("Marked {} interrupted dataset preparations as FAILED after restart.", interrupted.size());
        }

        List<DatasetPreparation> queued = preparationRepository
                .findAllByStatusOrderByCreatedAtAsc(DatasetPreparationStatus.QUEUED);
        for (DatasetPreparation preparation : queued) {
            try {
                worker.execute(preparation.getId());
            } catch (TaskRejectedException exception) {
                preparation.markFailed("La file locale de préparation est saturée après le redémarrage.");
                preparationRepository.save(preparation);
            }
        }
        if (!queued.isEmpty()) {
            LOGGER.info("Resubmitted {} queued dataset preparations after startup.", queued.size());
        }
    }
}
