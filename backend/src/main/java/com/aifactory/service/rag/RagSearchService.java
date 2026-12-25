package com.aifactory.service.rag;

import com.aifactory.api.rag.RagSearchRequest;
import com.aifactory.api.rag.RagSearchResponse;
import com.aifactory.domain.rag.RagIndex;
import com.aifactory.domain.rag.RagIndexStatus;
import com.aifactory.repository.project.AIProjectRepository;
import com.aifactory.repository.rag.RagIndexRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class RagSearchService {

    private final AIProjectRepository projectRepository;
    private final RagIndexRepository indexRepository;
    private final RagEngineClient engineClient;
    private final String embeddingModel;

    public RagSearchService(
            AIProjectRepository projectRepository,
            RagIndexRepository indexRepository,
            RagEngineClient engineClient,
            @Value("${aifactory.rag.embedding-model:embeddinggemma}") String embeddingModel
    ) {
        this.projectRepository = projectRepository;
        this.indexRepository = indexRepository;
        this.engineClient = engineClient;
        this.embeddingModel = embeddingModel;
    }

    @Transactional(readOnly = true)
    public RagSearchResponse search(UUID projectId, RagSearchRequest request) {
        if (!projectRepository.existsById(projectId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable.");
        }
        if (request.query() == null || request.query().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La question est obligatoire.");
        }

        List<RagIndex> indexes = indexRepository
                .findAllByProject_IdAndEmbeddingModelAndStatusOrderByCreatedAtDesc(
                        projectId,
                        embeddingModel,
                        RagIndexStatus.SUCCEEDED
                );
        if (indexes.isEmpty()) {
            return new RagSearchResponse(request.query(), embeddingModel, List.of());
        }

        String collectionName = indexes.getFirst().getCollectionName();
        List<UUID> indexIds = indexes.stream().map(RagIndex::getId).distinct().toList();

        try {
            JsonNode result = engineClient.search(
                    projectId,
                    collectionName,
                    indexIds,
                    request.query(),
                    request.normalizedLimit(),
                    embeddingModel
            );
            List<RagSearchResponse.RagSearchHit> hits = new ArrayList<>();
            JsonNode hitNodes = result.path("hits");
            if (!hitNodes.isArray()) {
                throw new IllegalStateException("Le moteur RAG a retourné des résultats invalides.");
            }
            for (JsonNode hit : hitNodes) {
                hits.add(new RagSearchResponse.RagSearchHit(
                        hit.path("score").asDouble(),
                        hit.path("content").asText(""),
                        uuidOrNull(hit.path("datasetId").asText(null)),
                        uuidOrNull(hit.path("datasetVersionId").asText(null)),
                        hit.path("versionNumber").asInt(),
                        hit.path("fileName").asText(""),
                        hit.path("chunkIndex").asInt(),
                        hit.path("sourceLocator").asText("")
                ));
            }
            return new RagSearchResponse(request.query(), embeddingModel, hits);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de lancer la recherche RAG locale.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La recherche RAG locale a été interrompue.", exception);
        }
    }

    private UUID uuidOrNull(String value) {
        if (value == null || value.isBlank()) return null;
        return UUID.fromString(value);
    }
}
