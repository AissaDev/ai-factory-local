package com.aifactory.service.dataset;

import com.aifactory.api.dataset.DatasetPreparationResponse;
import com.aifactory.domain.dataset.Dataset;
import com.aifactory.domain.dataset.DatasetPreparation;
import com.aifactory.domain.dataset.DatasetPreparationStatus;
import com.aifactory.domain.dataset.DatasetReviewStatus;
import com.aifactory.domain.dataset.DatasetTransformationType;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.dataset.DatasetVersionKind;
import com.aifactory.repository.dataset.DatasetPreparationRepository;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@Transactional
public class DatasetPreparationService {

    private static final List<String> REDACTION_FORMATS = List.of(".csv", ".json", ".jsonl", ".txt", ".md");

    private final DatasetRepository datasetRepository;
    private final DatasetVersionRepository versionRepository;
    private final DatasetPreparationRepository preparationRepository;
    private final DatasetPreparationWorker worker;

    public DatasetPreparationService(
            DatasetRepository datasetRepository,
            DatasetVersionRepository versionRepository,
            DatasetPreparationRepository preparationRepository,
            DatasetPreparationWorker worker
    ) {
        this.datasetRepository = datasetRepository;
        this.versionRepository = versionRepository;
        this.preparationRepository = preparationRepository;
        this.worker = worker;
    }

    public DatasetPreparationResponse requestEmailPhoneRedaction(
            UUID projectId,
            UUID datasetId,
            int versionNumber
    ) {
        Dataset dataset = datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));

        DatasetVersion sourceVersion = versionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable."
                ));

        String extension = extensionOf(sourceVersion.getOriginalFileName());
        if (!REDACTION_FORMATS.contains(extension)) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "La préparation REDACT_EMAIL_PHONE prend en charge CSV, JSON, JSONL, TXT et Markdown. PDF sera traité dans un prochain incrément."
            );
        }

        if (sourceVersion.getKind() == DatasetVersionKind.PREPARED
                && sourceVersion.getReviewStatus() != DatasetReviewStatus.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Une version préparée doit être approuvée avant de servir de nouvelle source."
            );
        }

        DatasetPreparation preparation = preparationRepository.save(
                DatasetPreparation.queued(sourceVersion, DatasetTransformationType.REDACT_EMAIL_PHONE)
        );

        UUID preparationId = preparation.getId();
        Runnable dispatch = () -> {
            try {
                worker.execute(preparationId);
            } catch (TaskRejectedException exception) {
                preparationRepository.findById(preparationId).ifPresent(queued -> {
                    if (queued.getStatus() == DatasetPreparationStatus.QUEUED) {
                        queued.markFailed("La file locale de préparation est saturée. Réessayez plus tard.");
                        preparationRepository.save(queued);
                    }
                });
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch.run();
                }
            });
        } else {
            dispatch.run();
        }

        return DatasetPreparationResponse.from(preparation);
    }

    @Transactional(readOnly = true)
    public DatasetPreparationResponse findOne(UUID projectId, UUID preparationId) {
        return preparationRepository.findByIdAndSourceVersion_Dataset_Project_Id(preparationId, projectId)
                .map(DatasetPreparationResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Préparation de dataset introuvable pour ce projet."
                ));
    }

    @Transactional(readOnly = true)
    public List<DatasetPreparationResponse> findAllForVersion(
            UUID projectId,
            UUID datasetId,
            int versionNumber
    ) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));
        DatasetVersion sourceVersion = versionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable."
                ));

        return preparationRepository.findAllBySourceVersion_IdOrderByCreatedAtDesc(sourceVersion.getId())
                .stream()
                .map(DatasetPreparationResponse::from)
                .toList();
    }

    public DatasetPreparationResponse approve(UUID projectId, UUID preparationId, String comment) {
        DatasetPreparation preparation = findPreparation(projectId, preparationId);
        if (preparation.getStatus() != DatasetPreparationStatus.READY_FOR_REVIEW) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seule une préparation en attente de revue peut être approuvée."
            );
        }

        DatasetVersion outputVersion = preparation.getOutputVersion();
        try {
            outputVersion.approve(comment);
            preparation.approve();
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        }
        preparationRepository.save(preparation);
        return DatasetPreparationResponse.from(preparation);
    }

    public DatasetPreparationResponse reject(UUID projectId, UUID preparationId, String comment) {
        DatasetPreparation preparation = findPreparation(projectId, preparationId);
        if (preparation.getStatus() != DatasetPreparationStatus.READY_FOR_REVIEW) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seule une préparation en attente de revue peut être rejetée."
            );
        }

        DatasetVersion outputVersion = preparation.getOutputVersion();
        try {
            outputVersion.reject(comment);
            preparation.reject();
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        }
        preparationRepository.save(preparation);
        return DatasetPreparationResponse.from(preparation);
    }

    private DatasetPreparation findPreparation(UUID projectId, UUID preparationId) {
        return preparationRepository.findByIdAndSourceVersion_Dataset_Project_Id(preparationId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Préparation de dataset introuvable pour ce projet."
                ));
    }

    private String extensionOf(String fileName) {
        int extensionIndex = fileName == null ? -1 : fileName.lastIndexOf('.');
        return extensionIndex < 0 ? "" : fileName.substring(extensionIndex).toLowerCase(Locale.ROOT);
    }
}
