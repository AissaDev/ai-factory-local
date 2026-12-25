package com.aifactory.service.dataset;

import com.aifactory.domain.dataset.Dataset;
import com.aifactory.domain.dataset.DatasetPreparation;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.infrastructure.storage.DatasetFileStorage;
import com.aifactory.repository.dataset.DatasetPreparationRepository;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.UUID;

@Service
public class DatasetPreparationCompletionService {

    private final DatasetPreparationRepository preparationRepository;
    private final DatasetRepository datasetRepository;
    private final DatasetVersionRepository versionRepository;
    private final DatasetFileStorage fileStorage;

    public DatasetPreparationCompletionService(
            DatasetPreparationRepository preparationRepository,
            DatasetRepository datasetRepository,
            DatasetVersionRepository versionRepository,
            DatasetFileStorage fileStorage
    ) {
        this.preparationRepository = preparationRepository;
        this.datasetRepository = datasetRepository;
        this.versionRepository = versionRepository;
        this.fileStorage = fileStorage;
    }

    @Transactional
    public void complete(UUID preparationId, Path generatedFile, String summaryJson, String expectedSha256) {
        DatasetPreparation preparation = preparationRepository.findWithSourceById(preparationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Préparation de dataset introuvable."
                ));

        DatasetVersion sourceVersion = preparation.getSourceVersion();
        Dataset sourceDataset = sourceVersion.getDataset();
        UUID projectId = sourceDataset.getProject().getId();

        Dataset dataset = datasetRepository.findByIdAndProject_IdForUpdate(
                        sourceDataset.getId(),
                        projectId
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset source introuvable."
                ));

        int nextVersion = versionRepository.findTopByDataset_IdOrderByVersionNumberDesc(dataset.getId())
                .map(version -> version.getVersionNumber() + 1)
                .orElseThrow(() -> new IllegalStateException("Le dataset source ne possède aucune version."));

        UUID outputVersionId = UUID.randomUUID();
        String outputFileName = fileStorage.redactedFileName(sourceVersion.getOriginalFileName());
        DatasetFileStorage.StoredDatasetFile storedFile = fileStorage.storeGenerated(
                projectId,
                outputVersionId,
                outputFileName,
                generatedFile
        );

        if (!storedFile.sha256().equalsIgnoreCase(expectedSha256)) {
            fileStorage.delete(storedFile.storageKey());
            throw new IllegalStateException("L'empreinte du fichier préparé ne correspond pas au résumé Python.");
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        fileStorage.delete(storedFile.storageKey());
                    }
                }
            });
        }

        DatasetVersion outputVersion = DatasetVersion.prepared(
                outputVersionId,
                dataset,
                nextVersion,
                storedFile.originalFileName(),
                storedFile.contentType(),
                storedFile.fileSizeBytes(),
                storedFile.sha256(),
                storedFile.storageKey(),
                sourceVersion,
                preparation.getTransformationType().name(),
                summaryJson
        );

        DatasetVersion savedVersion = versionRepository.save(outputVersion);
        dataset.touch();
        preparation.markReadyForReview(savedVersion, summaryJson);
        preparationRepository.save(preparation);
    }
}
