package com.aifactory.service.dataset;

import com.aifactory.domain.dataset.DatasetAnalysis;
import com.aifactory.domain.dataset.DatasetAnalysisStatus;
import com.aifactory.repository.dataset.DatasetAnalysisRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DatasetAnalysisRecovery {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatasetAnalysisRecovery.class);

    private final DatasetAnalysisRepository analysisRepository;
    private final DatasetAnalysisWorker worker;

    public DatasetAnalysisRecovery(
            DatasetAnalysisRepository analysisRepository,
            DatasetAnalysisWorker worker
    ) {
        this.analysisRepository = analysisRepository;
        this.worker = worker;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverPendingAnalyses() {
        List<DatasetAnalysis> interrupted = analysisRepository
                .findAllByStatusOrderByCreatedAtAsc(DatasetAnalysisStatus.RUNNING);
        for (DatasetAnalysis analysis : interrupted) {
            analysis.markFailed("Le serveur a redémarré pendant le profilage. Relancez l'analyse.");
        }
        if (!interrupted.isEmpty()) {
            analysisRepository.saveAll(interrupted);
            LOGGER.warn("Marked {} interrupted dataset profile analyses as FAILED after restart.", interrupted.size());
        }

        List<DatasetAnalysis> queued = analysisRepository
                .findAllByStatusOrderByCreatedAtAsc(DatasetAnalysisStatus.QUEUED);
        for (DatasetAnalysis analysis : queued) {
            try {
                worker.execute(analysis.getId());
            } catch (TaskRejectedException exception) {
                analysis.markFailed("La file locale d'analyses est saturée après le redémarrage.");
                analysisRepository.save(analysis);
            }
        }
        if (!queued.isEmpty()) {
            LOGGER.info("Resubmitted {} queued dataset profile analyses after startup.", queued.size());
        }
    }
}
