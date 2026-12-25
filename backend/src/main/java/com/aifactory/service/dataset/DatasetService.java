package com.aifactory.service.dataset;

import com.aifactory.api.dataset.DatasetResponse;
import com.aifactory.api.dataset.DatasetVersionResponse;
import com.aifactory.domain.dataset.Dataset;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.infrastructure.storage.DatasetFileStorage;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import com.aifactory.repository.project.AIProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class DatasetService {

    private final AIProjectRepository projectRepository;
    private final DatasetRepository datasetRepository;
    private final DatasetVersionRepository datasetVersionRepository;
    private final DatasetFileStorage fileStorage;

    public DatasetService(
            AIProjectRepository projectRepository,
            DatasetRepository datasetRepository,
            DatasetVersionRepository datasetVersionRepository,
            DatasetFileStorage fileStorage
    ) {
        this.projectRepository = projectRepository;
        this.datasetRepository = datasetRepository;
        this.datasetVersionRepository = datasetVersionRepository;
        this.fileStorage = fileStorage;
    }

    public DatasetResponse create(
            UUID projectId,
            String name,
            String description,
            DataClassification requestedClassification,
            MultipartFile file
    ) {
        AIProject project = findProject(projectId);
        validateMetadata(name, description);

        DataClassification classification = requestedClassification == null
                ? project.getDefaultDataClassification()
                : requestedClassification;
        if (classification.securityLevel() < project.getDefaultDataClassification().securityLevel()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Un dataset ne peut pas réduire la classification de sécurité de son projet."
            );
        }

        Dataset dataset = datasetRepository.save(Dataset.create(
                project,
                name.trim(),
                description == null ? null : description.trim(),
                classification
        ));

        DatasetVersionResponse firstVersion = saveVersion(dataset, 1, file);
        return DatasetResponse.from(dataset, firstVersion);
    }

    public DatasetVersionResponse addVersion(
            UUID projectId,
            UUID datasetId,
            MultipartFile file
    ) {
        Dataset dataset = datasetRepository.findByIdAndProject_IdForUpdate(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));

        int nextVersion = datasetVersionRepository
                .findTopByDataset_IdOrderByVersionNumberDesc(datasetId)
                .map(version -> version.getVersionNumber() + 1)
                .orElse(1);

        return saveVersion(dataset, nextVersion, file);
    }

    @Transactional(readOnly = true)
    public List<DatasetResponse> findAll(UUID projectId) {
        findProject(projectId);
        return datasetRepository.findAllByProject_IdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(dataset -> {
                    DatasetVersionResponse latest = datasetVersionRepository
                            .findTopByDataset_IdOrderByVersionNumberDesc(dataset.getId())
                            .map(DatasetVersionResponse::from)
                            .orElse(null);
                    return DatasetResponse.from(dataset, latest);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DatasetVersionResponse> findVersions(UUID projectId, UUID datasetId) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));

        return datasetVersionRepository.findAllByDataset_IdOrderByVersionNumberDesc(datasetId)
                .stream()
                .map(DatasetVersionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DatasetVersionResponse findVersion(UUID projectId, UUID datasetId, int versionNumber) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));

        return datasetVersionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .map(DatasetVersionResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable."
                ));
    }

    @Transactional(readOnly = true)
    public DatasetFileStorage.DownloadedDatasetFile downloadVersion(
            UUID projectId,
            UUID datasetId,
            int versionNumber
    ) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));

        DatasetVersion version = datasetVersionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable."
                ));
        return fileStorage.openForRead(version.getStorageKey(), version.getOriginalFileName());
    }

    private DatasetVersionResponse saveVersion(Dataset dataset, int versionNumber, MultipartFile file) {
        UUID versionId = UUID.randomUUID();
        DatasetFileStorage.StoredDatasetFile storedFile = fileStorage.store(
                dataset.getProject().getId(),
                versionId,
                file
        );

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

        try {
            DatasetVersion version = DatasetVersion.create(
                    versionId,
                    dataset,
                    versionNumber,
                    storedFile.originalFileName(),
                    storedFile.contentType(),
                    storedFile.fileSizeBytes(),
                    storedFile.sha256(),
                    storedFile.storageKey()
            );
            DatasetVersion saved = datasetVersionRepository.save(version);
            dataset.touch();
            return DatasetVersionResponse.from(saved);
        } catch (RuntimeException exception) {
            fileStorage.delete(storedFile.storageKey());
            throw exception;
        }
    }

    private AIProject findProject(UUID projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Projet introuvable : " + projectId
                ));
    }

    private void validateMetadata(String name, String description) {
        if (name == null || name.isBlank() || name.trim().length() > 120) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le nom du dataset est obligatoire et limité à 120 caractères."
            );
        }
        if (description != null && description.length() > 2_000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La description du dataset est limitée à 2 000 caractères."
            );
        }
    }
}
