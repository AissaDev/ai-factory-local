package com.aifactory.service.rag;

import com.aifactory.api.rag.RagAnswerResponse;
import com.aifactory.api.rag.RagSearchRequest;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class RagAnswerService {

    private static final String ABSTENTION =
            "Je ne trouve pas cette information dans les documents indexés.";
    private static final Pattern INLINE_CITATION = Pattern.compile("\\[(S\\d+)\\]");

    private final AIProjectRepository projectRepository;
    private final RagIndexRepository indexRepository;
    private final RagEngineClient engineClient;
    private final String embeddingModel;
    private final String chatModel;
    private final boolean allowRemoteServices;

    public RagAnswerService(
            AIProjectRepository projectRepository,
            RagIndexRepository indexRepository,
            RagEngineClient engineClient,
            @Value("${aifactory.rag.embedding-model:embeddinggemma}") String embeddingModel,
            @Value("${aifactory.rag.chat-model:llama3}") String chatModel,
            @Value("${aifactory.rag.allow-remote-services:false}") boolean allowRemoteServices
    ) {
        this.projectRepository = projectRepository;
        this.indexRepository = indexRepository;
        this.engineClient = engineClient;
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
        this.allowRemoteServices = allowRemoteServices;
    }

    @Transactional(readOnly = true)
    public RagAnswerResponse answer(UUID projectId, RagSearchRequest request) {
        AIProject project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable."));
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
            return new RagAnswerResponse(
                    request.query(),
                    embeddingModel,
                    chatModel,
                    ABSTENTION,
                    false,
                    List.of()
            );
        }
        validateRemotePolicy(project, indexes);

        String collectionName = indexes.get(0).getCollectionName();
        List<UUID> indexIds = indexes.stream().map(RagIndex::getId).distinct().toList();

        try {
            JsonNode result = engineClient.answer(
                    projectId,
                    collectionName,
                    indexIds,
                    request.query(),
                    request.normalizedLimit(),
                    embeddingModel,
                    chatModel
            );
            return toResponse(request.query(), result);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de lancer la génération RAG locale.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La génération RAG locale a été interrompue.", exception);
        }
    }

    private RagAnswerResponse toResponse(String query, JsonNode result) {
        String answer = result.path("answer").asText("");
        boolean grounded = result.path("grounded").asBoolean(false);
        String returnedChatModel = result.path("chatModel").asText(chatModel);
        JsonNode citationNodes = result.path("citations");
        if (!citationNodes.isArray()) {
            throw new IllegalStateException("Le moteur RAG a retourné des citations invalides.");
        }

        List<RagAnswerResponse.Citation> citations = new ArrayList<>();
        Set<String> citationIds = new HashSet<>();
        for (JsonNode node : citationNodes) {
            String id = node.path("id").asText("");
            if (!id.matches("S[1-9][0-9]*") || !citationIds.add(id)) {
                throw new IllegalStateException("Le moteur RAG a retourné un identifiant de citation invalide.");
            }
            citations.add(new RagAnswerResponse.Citation(
                    id,
                    node.path("content").asText(""),
                    node.path("fileName").asText(""),
                    node.path("versionNumber").asInt(),
                    node.path("sourceLocator").asText(""),
                    node.path("score").asDouble(),
                    uuidOrNull(node.path("datasetId").asText(null)),
                    uuidOrNull(node.path("datasetVersionId").asText(null)),
                    node.path("chunkIndex").asInt()
            ));
        }

        if (!grounded) {
            if (!citations.isEmpty()) {
                throw new IllegalStateException("Une réponse non étayée ne peut pas contenir de citations.");
            }
            return new RagAnswerResponse(query, embeddingModel, returnedChatModel, ABSTENTION, false, List.of());
        }

        Matcher matcher = INLINE_CITATION.matcher(answer);
        Set<String> inlineIds = new HashSet<>();
        while (matcher.find()) inlineIds.add(matcher.group(1));

        if (answer.isBlank() || citations.isEmpty() || !inlineIds.equals(citationIds)) {
            return new RagAnswerResponse(query, embeddingModel, returnedChatModel, ABSTENTION, false, List.of());
        }

        return new RagAnswerResponse(query, embeddingModel, returnedChatModel, answer, true, List.copyOf(citations));
    }

    private void validateRemotePolicy(AIProject project, List<RagIndex> indexes) {
        if (!allowRemoteServices) return;
        if (project.getDefaultTeacherDataPolicy() != TeacherDataPolicy.APPROVED_REMOTE) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Les services RAG distants exigent la politique APPROVED_REMOTE du projet."
            );
        }
        boolean containsRestrictedData = indexes.stream().anyMatch(index ->
                index.getDatasetVersion().getDataset().getDataClassification().securityLevel()
                        >= DataClassification.CONFIDENTIAL.securityLevel()
        );
        if (containsRestrictedData
                || project.getDefaultDataClassification().securityLevel()
                        >= DataClassification.CONFIDENTIAL.securityLevel()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "La génération distante est interdite pour des données CONFIDENTIAL/RESTRICTED."
            );
        }
    }

    private UUID uuidOrNull(String value) {
        if (value == null || value.isBlank()) return null;
        return UUID.fromString(value);
    }
}
