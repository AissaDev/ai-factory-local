package com.aifactory.service.model;

import com.aifactory.api.model.BaseModelResponse;
import com.aifactory.api.model.RegisterBaseModelRequest;
import com.aifactory.domain.model.BaseModelReference;
import com.aifactory.domain.model.ModelSourceType;
import com.aifactory.domain.project.AIProject;
import com.aifactory.repository.model.BaseModelReferenceRepository;
import com.aifactory.repository.project.AIProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class BaseModelCatalogService {

    private final AIProjectRepository projectRepository;
    private final BaseModelReferenceRepository modelRepository;

    public BaseModelCatalogService(
            AIProjectRepository projectRepository,
            BaseModelReferenceRepository modelRepository
    ) {
        this.projectRepository = projectRepository;
        this.modelRepository = modelRepository;
    }

    public BaseModelResponse register(UUID projectId, RegisterBaseModelRequest request) {
        AIProject project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Projet introuvable : " + projectId
                ));

        validateRequest(request);
        String modelReference = request.modelReference().trim();

        if (modelRepository.findByProject_IdAndModelReference(projectId, modelReference).isPresent()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cette référence de modèle est déjà enregistrée dans le projet."
            );
        }

        BaseModelReference model = BaseModelReference.register(
                project,
                modelReference,
                request.displayName().trim(),
                request.sourceType(),
                request.licenseIdentifier() == null ? null : request.licenseIdentifier().trim()
        );
        return BaseModelResponse.from(modelRepository.save(model));
    }

    @Transactional(readOnly = true)
    public List<BaseModelResponse> findAll(UUID projectId) {
        if (!projectRepository.existsById(projectId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable : " + projectId);
        }
        return modelRepository.findAllByProject_IdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(BaseModelResponse::from)
                .toList();
    }

    private void validateRequest(RegisterBaseModelRequest request) {
        if (request.displayName() == null || request.displayName().isBlank()
                || request.displayName().trim().length() > 160) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le nom du modèle est obligatoire et limité à 160 caractères."
            );
        }
        if (request.modelReference() == null || request.modelReference().isBlank()
                || request.modelReference().trim().length() > 500
                || request.modelReference().contains(" ")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La référence du modèle est obligatoire et doit être un identifiant sans espace."
            );
        }
        if (request.sourceType() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La source du modèle est obligatoire.");
        }
        if (request.licenseIdentifier() != null && request.licenseIdentifier().length() > 160) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "L'identifiant de licence est limité à 160 caractères."
            );
        }

        String expectedPrefix = switch (request.sourceType()) {
            case HUGGING_FACE -> "hf://";
            case OLLAMA -> "ollama://";
            case LOCAL_DIRECTORY -> "local://";
        };
        if (!request.modelReference().trim().startsWith(expectedPrefix)
                || request.modelReference().trim().length() <= expectedPrefix.length()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La référence doit commencer par " + expectedPrefix + " et contenir un identifiant."
            );
        }
    }
}
