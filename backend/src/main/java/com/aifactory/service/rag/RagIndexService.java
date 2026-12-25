package com.aifactory.service.rag;

import com.aifactory.api.rag.RagIndexResponse;
import com.aifactory.domain.dataset.DatasetReviewStatus;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.dataset.DatasetVersionKind;
import com.aifactory.domain.rag.RagIndex;
import com.aifactory.domain.rag.RagIndexStatus;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import com.aifactory.repository.project.AIProjectRepository;
import com.aifactory.repository.rag.RagIndexRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class RagIndexService {

    private final AIProjectRepository projectRepository;
    private final DatasetRepository datasetRepository;
    private final DatasetVersionRepository versionRepository;
    private final RagIndexRepository indexRepository;
    private final RagIndexWorker worker;
    private final RagIndexFailureService failureService;
    private final String embeddingModel;
    private final boolean allowRemoteServices;

    public RagIndexService(
            AIProjectRepository projectRepository,
            DatasetRepository datasetRepository,
            DatasetVersionRepository versionRepository,
            RagIndexRepository indexRepository,
            RagIndexWorker worker,
            RagIndexFailureService failureService,
            @Value("${aifactory.rag.embedding-model:embeddinggemma}") String embeddingModel,
            @Value("${aifactory.rag.allow-remote-services:false}") boolean allowRemoteServices
    ) {
        this.projectRepository = projectRepository;
        this.datasetRepository = datasetRepository;
        this.versionRepository = versionRepository;
        this.indexRepository = indexRepository;
        this.worker = worker;
        this.failureService = failureService;
        this.embeddingModel = embeddingModel;
        this.allowRemoteServices = allowRemoteServices;
    }

    public RagIndexResponse requestIndex(UUID projectId, UUID datasetId, int versionNumber) {
        var project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable."));
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dataset introuvable pour ce projet."));

        DatasetVersion version = versionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version de dataset introuvable."));

        validateRemoteDataPolicy(project.getDefaultTeacherDataPolicy(), project.getDefaultDataClassification(),
                version.getDataset().getDataClassification());

        if (version.getKind() == DatasetVersionKind.PREPARED
                && version.getReviewStatus() != DatasetReviewStatus.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Une version préparée doit être approuvée manuellement avant son indexation RAG."
            );
        }

        var existing = indexRepository.findAllByDatasetVersion_IdOrderByCreatedAtDesc(version.getId())
                .stream()
                .filter(index -> embeddingModel.equals(index.getEmbeddingModel()))
                .filter(index -> index.getStatus() == RagIndexStatus.SUCCEEDED
                        || index.getStatus() == RagIndexStatus.QUEUED
                        || index.getStatus() == RagIndexStatus.RUNNING)
                .findFirst();
        if (existing.isPresent()) {
            return RagIndexResponse.from(existing.get());
        }

        String collectionName = RagCollectionNames.forProject(projectId, embeddingModel);
        RagIndex saved = indexRepository.save(RagIndex.queued(project, version, embeddingModel, collectionName));
        UUID indexId = saved.getId();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(indexId);
                }
            });
        } else {
            dispatch(indexId);
        }

        return RagIndexResponse.from(saved);
    }

    private void dispatch(UUID indexId) {
        try {
            worker.execute(indexId);
        } catch (TaskRejectedException exception) {
            failureService.failIfQueued(
                    indexId,
                    "La file locale d'indexation RAG est saturée. Réessayez plus tard."
            );
        }
    }

    private void validateRemoteDataPolicy(
            TeacherDataPolicy policy,
            DataClassification projectClassification,
            DataClassification datasetClassification
    ) {
        if (!allowRemoteServices) return;
        if (policy != TeacherDataPolicy.APPROVED_REMOTE) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Les services RAG distants exigent la politique APPROVED_REMOTE du projet."
            );
        }
        if (projectClassification.securityLevel() >= DataClassification.CONFIDENTIAL.securityLevel()
                || datasetClassification.securityLevel() >= DataClassification.CONFIDENTIAL.securityLevel()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Les données CONFIDENTIAL/RESTRICTED ne peuvent pas être envoyées vers des services RAG distants."
            );
        }
    }

    @Transactional(readOnly = true)
    public RagIndexResponse findOne(UUID projectId, UUID indexId) {
        return indexRepository.findByIdAndProject_Id(indexId, projectId)
                .map(RagIndexResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Index RAG introuvable pour ce projet."
                ));
    }

    @Transactional(readOnly = true)
    public List<RagIndexResponse> findAllForVersion(UUID projectId, UUID datasetId, int versionNumber) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dataset introuvable pour ce projet."));
        DatasetVersion version = versionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version de dataset introuvable."));
        return indexRepository.findAllByDatasetVersion_IdOrderByCreatedAtDesc(version.getId())
                .stream()
                .map(RagIndexResponse::from)
                .toList();
    }
}
