package com.aifactory.service.production;

import com.aifactory.api.production.CreateProductionRunRequest;
import com.aifactory.api.production.ProductionRunResponse;
import com.aifactory.domain.dataset.DatasetReviewStatus;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.dataset.DatasetVersionKind;
import com.aifactory.domain.model.BaseModelReference;
import com.aifactory.domain.production.ProductionRun;
import com.aifactory.domain.production.ProductionStrategy;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import com.aifactory.repository.model.BaseModelReferenceRepository;
import com.aifactory.repository.production.ProductionRunRepository;
import com.aifactory.repository.project.AIProjectRepository;
import com.aifactory.service.project.ProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ProductionRunService {

    private final AIProjectRepository projectRepository;
    private final DatasetVersionRepository datasetVersionRepository;
    private final BaseModelReferenceRepository baseModelRepository;
    private final ProductionRunRepository productionRunRepository;

    public ProductionRunService(
            AIProjectRepository projectRepository,
            DatasetVersionRepository datasetVersionRepository,
            BaseModelReferenceRepository baseModelRepository,
            ProductionRunRepository productionRunRepository
    ) {
        this.projectRepository = projectRepository;
        this.datasetVersionRepository = datasetVersionRepository;
        this.baseModelRepository = baseModelRepository;
        this.productionRunRepository = productionRunRepository;
    }

    public ProductionRunResponse create(UUID projectId, CreateProductionRunRequest request) {
        AIProject project = findProject(projectId);

        ProductionStrategy strategy = request.requestedStrategy() == null
                ? ProductionStrategy.AUTO
                : request.requestedStrategy();
        TeacherDataPolicy teacherPolicy = request.teacherDataPolicy() == null
                ? project.getDefaultTeacherDataPolicy()
                : request.teacherDataPolicy();

        DatasetVersion datasetVersion = resolveDatasetVersion(projectId, request.datasetVersionId());
        BaseModelReference baseModel = resolveBaseModel(projectId, request.baseModelReference());

        validateInputs(strategy, datasetVersion, baseModel);
        validatePreparedDatasetReview(datasetVersion);

        DataClassification minimumClassification = project.getDefaultDataClassification();
        if (datasetVersion != null
                && datasetVersion.getDataset().getDataClassification().securityLevel()
                > minimumClassification.securityLevel()) {
            minimumClassification = datasetVersion.getDataset().getDataClassification();
        }

        DataClassification classification = resolveDataClassification(
                minimumClassification,
                request.dataClassification()
        );
        validateTeacherDataPolicy(teacherPolicy, classification);

        ProductionRun run = ProductionRun.draft(
                project,
                request.name().trim(),
                request.objective().trim(),
                strategy,
                datasetVersion,
                baseModel,
                teacherPolicy,
                classification
        );

        return ProductionRunResponse.from(productionRunRepository.save(run));
    }

    @Transactional(readOnly = true)
    public List<ProductionRunResponse> findAllForProject(UUID projectId) {
        ensureProjectExists(projectId);
        return productionRunRepository.findAllByProject_IdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(ProductionRunResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductionRunResponse findOne(UUID projectId, UUID runId) {
        ensureProjectExists(projectId);
        return productionRunRepository.findByIdAndProject_Id(runId, projectId)
                .map(ProductionRunResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Production run introuvable : " + runId
                ));
    }

    private AIProject findProject(UUID projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Projet introuvable : " + projectId
                ));
    }

    private void ensureProjectExists(UUID projectId) {
        if (!projectRepository.existsById(projectId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Projet introuvable : " + projectId
            );
        }
    }

    private DatasetVersion resolveDatasetVersion(UUID projectId, UUID datasetVersionId) {
        if (datasetVersionId == null) {
            return null;
        }
        return datasetVersionRepository.findByIdAndDataset_Project_Id(datasetVersionId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable dans ce projet."
                ));
    }

    private BaseModelReference resolveBaseModel(UUID projectId, String requestedReference) {
        String modelReference = normalizeModelReference(requestedReference);
        if (modelReference == null) {
            return null;
        }
        return baseModelRepository.findByProject_IdAndModelReference(projectId, modelReference)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Modèle de base non enregistré dans ce projet."
                ));
    }

    private void validatePreparedDatasetReview(DatasetVersion datasetVersion) {
        if (datasetVersion != null
                && datasetVersion.getKind() == DatasetVersionKind.PREPARED
                && datasetVersion.getReviewStatus() != DatasetReviewStatus.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Une version préparée doit être approuvée manuellement avant de servir à une production."
            );
        }
    }

    private void validateInputs(
            ProductionStrategy strategy,
            DatasetVersion datasetVersion,
            BaseModelReference baseModel
    ) {
        boolean hasDataset = datasetVersion != null;
        boolean hasModel = baseModel != null;

        if (!hasDataset && !hasModel) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Une production doit partir d'au moins un dataset ou d'un modèle de base enregistré."
            );
        }

        if (strategy != ProductionStrategy.AUTO && (!hasDataset || !hasModel)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Les stratégies FINE_TUNING, RAG et HYBRID exigent un dataset et un modèle enregistrés dans le projet."
            );
        }
    }

    private DataClassification resolveDataClassification(
            DataClassification minimumClassification,
            DataClassification requestedClassification
    ) {
        if (requestedClassification == null) {
            return minimumClassification;
        }
        if (requestedClassification.securityLevel() < minimumClassification.securityLevel()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Une production ne peut pas réduire la classification du projet ou de son dataset."
            );
        }
        return requestedClassification;
    }

    private void validateTeacherDataPolicy(
            TeacherDataPolicy teacherPolicy,
            DataClassification classification
    ) {
        if (ProjectService.isRestricted(classification)
                && teacherPolicy != TeacherDataPolicy.LOCAL_ONLY) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Les données CONFIDENTIAL/RESTRICTED ne peuvent pas être confiées à un enseignant distant."
            );
        }
    }

    private String normalizeModelReference(String modelReference) {
        if (modelReference == null || modelReference.isBlank()) {
            return null;
        }
        return modelReference.trim();
    }
}
