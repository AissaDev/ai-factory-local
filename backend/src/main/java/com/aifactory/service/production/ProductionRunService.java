package com.aifactory.service.production;

import com.aifactory.api.production.CreateProductionRunRequest;
import com.aifactory.api.production.ProductionRunResponse;
import com.aifactory.domain.production.ProductionRun;
import com.aifactory.domain.production.ProductionStrategy;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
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
    private final ProductionRunRepository productionRunRepository;

    public ProductionRunService(
            AIProjectRepository projectRepository,
            ProductionRunRepository productionRunRepository
    ) {
        this.projectRepository = projectRepository;
        this.productionRunRepository = productionRunRepository;
    }

    public ProductionRunResponse create(UUID projectId, CreateProductionRunRequest request) {
        AIProject project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Projet introuvable : " + projectId
                ));

        ProductionStrategy strategy = request.requestedStrategy() == null
                ? ProductionStrategy.AUTO
                : request.requestedStrategy();
        TeacherDataPolicy teacherPolicy = request.teacherDataPolicy() == null
                ? project.getDefaultTeacherDataPolicy()
                : request.teacherDataPolicy();
        DataClassification classification = resolveDataClassification(
                project.getDefaultDataClassification(),
                request.dataClassification()
        );

        String modelReference = normalizeModelReference(request.baseModelReference());
        validateInputs(strategy, request.datasetVersionId(), modelReference);
        validateTeacherDataPolicy(teacherPolicy, classification);

        ProductionRun run = ProductionRun.draft(
                project,
                request.name().trim(),
                request.objective().trim(),
                strategy,
                request.datasetVersionId(),
                modelReference,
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

    private void ensureProjectExists(UUID projectId) {
        if (!projectRepository.existsById(projectId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Projet introuvable : " + projectId
            );
        }
    }

    private void validateInputs(
            ProductionStrategy strategy,
            UUID datasetVersionId,
            String baseModelReference
    ) {
        boolean hasDataset = datasetVersionId != null;
        boolean hasModel = baseModelReference != null;

        if (!hasDataset && !hasModel) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Une production doit partir d'au moins un dataset ou d'un modèle de base."
            );
        }

        if (strategy != ProductionStrategy.AUTO && (!hasDataset || !hasModel)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Les stratégies FINE_TUNING, RAG et HYBRID exigent une référence de dataset et un modèle de base."
            );
        }
    }

    private DataClassification resolveDataClassification(
            DataClassification projectClassification,
            DataClassification requestedClassification
    ) {
        if (requestedClassification == null) {
            return projectClassification;
        }
        if (classificationLevel(requestedClassification) < classificationLevel(projectClassification)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Une production ne peut pas réduire la classification de sécurité de son projet."
            );
        }
        return requestedClassification;
    }

    private int classificationLevel(DataClassification classification) {
        return switch (classification) {
            case PUBLIC -> 0;
            case INTERNAL -> 1;
            case CONFIDENTIAL -> 2;
            case RESTRICTED -> 3;
        };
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
