package com.aifactory.service.rag;

import com.aifactory.domain.rag.RagIndex;
import com.aifactory.domain.rag.RagIndexStatus;
import com.aifactory.infrastructure.storage.DatasetFileStorage;
import com.aifactory.repository.rag.RagIndexRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.UUID;

@Component
public class RagIndexWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(RagIndexWorker.class);

    private final RagIndexRepository indexRepository;
    private final DatasetFileStorage fileStorage;
    private final RagEngineClient engineClient;

    public RagIndexWorker(
            RagIndexRepository indexRepository,
            DatasetFileStorage fileStorage,
            RagEngineClient engineClient
    ) {
        this.indexRepository = indexRepository;
        this.fileStorage = fileStorage;
        this.engineClient = engineClient;
    }

    @Async("ragIndexExecutor")
    public void execute(UUID indexId) {
        RagIndex index = indexRepository.findWithReferencesById(indexId).orElse(null);
        if (index == null || index.getStatus() != RagIndexStatus.QUEUED) {
            return;
        }

        try {
            index.markRunning();
            indexRepository.save(index);

            var version = index.getDatasetVersion();
            Path sourceFile = fileStorage.resolveForRead(version.getStorageKey());

            JsonNode result = engineClient.index(
                    sourceFile,
                    index.getId(),
                    index.getProject().getId(),
                    version.getDataset().getId(),
                    version.getId(),
                    version.getVersionNumber(),
                    version.getOriginalFileName(),
                    version.getSha256(),
                    index.getEmbeddingModel(),
                    index.getCollectionName()
            );

            String resultModel = result.path("embeddingModel").asText();
            int chunks = result.path("chunkCount").asInt(0);
            int dimensions = result.path("vectorDimensions").asInt(0);
            if (!index.getEmbeddingModel().equals(resultModel) || chunks < 1 || dimensions < 1) {
                throw new IllegalStateException("Le moteur RAG a retourné des métadonnées d'index invalides.");
            }

            RagIndex completed = indexRepository.findById(indexId).orElseThrow();
            completed.markSucceeded(chunks, dimensions);
            indexRepository.save(completed);
        } catch (RagEngineClient.RagEngineTimeoutException exception) {
            markTimedOut(indexId);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOGGER.warn("RAG index {} was interrupted.", indexId);
            markFailed(indexId);
        } catch (Exception exception) {
            LOGGER.error("RAG index {} failed.", indexId, exception);
            markFailed(indexId);
        }
    }

    private void markFailed(UUID indexId) {
        indexRepository.findById(indexId).ifPresent(index -> {
            if (index.getStatus() == RagIndexStatus.QUEUED || index.getStatus() == RagIndexStatus.RUNNING) {
                index.markFailed("L'indexation RAG locale a échoué. Vérifiez le format du document, Ollama, Qdrant et le modèle d'embedding.");
                indexRepository.save(index);
            }
        });
    }

    private void markTimedOut(UUID indexId) {
        indexRepository.findById(indexId).ifPresent(index -> {
            if (index.getStatus() == RagIndexStatus.QUEUED || index.getStatus() == RagIndexStatus.RUNNING) {
                index.markTimedOut();
                indexRepository.save(index);
            }
        });
    }
}
