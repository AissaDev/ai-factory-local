package com.aifactory.service.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Component
public class RagEngineClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(RagEngineClient.class);
    private static final long MAX_OUTPUT_BYTES = 2L * 1024 * 1024;

    private final ObjectMapper objectMapper;
    private final String pythonExecutable;
    private final Path scriptsDirectory;
    private final String ollamaUrl;
    private final String qdrantUrl;
    private final String qdrantApiKey;
    private final boolean allowRemoteServices;
    private final Duration indexTimeout;
    private final Duration queryTimeout;
    private final Duration answerTimeout;

    public RagEngineClient(
            ObjectMapper objectMapper,
            @Value("${aifactory.ai-engine.python-executable:python}") String pythonExecutable,
            @Value("${aifactory.ai-engine.scripts-path:../ai-engine/scripts}") String scriptsDirectory,
            @Value("${aifactory.rag.ollama-url:http://127.0.0.1:11434}") String ollamaUrl,
            @Value("${aifactory.rag.qdrant-url:http://127.0.0.1:6333}") String qdrantUrl,
            @Value("${aifactory.rag.qdrant-api-key:}") String qdrantApiKey,
            @Value("${aifactory.rag.allow-remote-services:false}") boolean allowRemoteServices,
            @Value("${aifactory.rag.index-timeout-seconds:600}") long indexTimeoutSeconds,
            @Value("${aifactory.rag.query-timeout-seconds:60}") long queryTimeoutSeconds,
            @Value("${aifactory.rag.answer-timeout-seconds:180}") long answerTimeoutSeconds
    ) {
        this.objectMapper = objectMapper;
        this.pythonExecutable = pythonExecutable;
        this.scriptsDirectory = Path.of(scriptsDirectory).toAbsolutePath().normalize();
        this.ollamaUrl = ollamaUrl;
        this.qdrantUrl = qdrantUrl;
        this.qdrantApiKey = qdrantApiKey;
        this.allowRemoteServices = allowRemoteServices;
        this.indexTimeout = Duration.ofSeconds(Math.max(30, indexTimeoutSeconds));
        this.queryTimeout = Duration.ofSeconds(Math.max(5, queryTimeoutSeconds));
        this.answerTimeout = Duration.ofSeconds(Math.max(10, answerTimeoutSeconds));
    }

    public JsonNode index(
            Path file,
            UUID indexId,
            UUID projectId,
            UUID datasetId,
            UUID datasetVersionId,
            int versionNumber,
            String fileName,
            String sha256,
            String embeddingModel,
            String collectionName
    ) throws IOException, InterruptedException {
        return execute(
                List.of(
                        "index",
                        "--file", file.toString(),
                        "--file-name", fileName,
                        "--project-id", projectId.toString(),
                        "--dataset-id", datasetId.toString(),
                        "--dataset-version-id", datasetVersionId.toString(),
                        "--version-number", Integer.toString(versionNumber),
                        "--sha256", sha256,
                        "--index-id", indexId.toString(),
                        "--embedding-model", embeddingModel,
                        "--collection-name", collectionName
                ),
                null,
                indexTimeout
        );
    }

    public JsonNode search(
            UUID projectId,
            String collectionName,
            List<UUID> indexIds,
            String query,
            int limit,
            String embeddingModel
    ) throws IOException, InterruptedException {
        List<String> arguments = List.of(
                "search",
                "--query-stdin",
                "--project-id", projectId.toString(),
                "--index-ids", objectMapper.writeValueAsString(indexIds.stream().map(UUID::toString).toList()),
                "--embedding-model", embeddingModel,
                "--collection-name", collectionName,
                "--limit", Integer.toString(limit)
        );
        return execute(arguments, query, queryTimeout);
    }

    public JsonNode answer(
            UUID projectId,
            String collectionName,
            List<UUID> indexIds,
            String question,
            int limit,
            String embeddingModel,
            String chatModel
    ) throws IOException, InterruptedException {
        List<String> arguments = List.of(
                "answer",
                "--question-stdin",
                "--project-id", projectId.toString(),
                "--index-ids", objectMapper.writeValueAsString(indexIds.stream().map(UUID::toString).toList()),
                "--embedding-model", embeddingModel,
                "--chat-model", chatModel,
                "--collection-name", collectionName,
                "--limit", Integer.toString(limit)
        );
        return execute(arguments, question, answerTimeout);
    }

    private JsonNode execute(List<String> arguments, String standardInput, Duration timeout)
            throws IOException, InterruptedException {
        Path script = scriptsDirectory.resolve("rag_engine.py").normalize();
        if (!script.startsWith(scriptsDirectory) || !Files.isRegularFile(script) || Files.isSymbolicLink(script)) {
            throw new IllegalStateException("Le script local du moteur RAG est introuvable.");
        }

        Path temporaryDirectory = Files.createTempDirectory("aifactory-rag-");
        try {
            Path stdoutFile = temporaryDirectory.resolve("rag-output.json");
            Path stderrFile = temporaryDirectory.resolve("rag-error.log");

            var command = new java.util.ArrayList<String>();
            command.add(pythonExecutable);
            command.add(script.toString());
            command.addAll(arguments);

            ProcessBuilder processBuilder = new ProcessBuilder(command)
                    .directory(scriptsDirectory.toFile())
                    .redirectOutput(stdoutFile.toFile())
                    .redirectError(stderrFile.toFile());

            var environment = processBuilder.environment();
            environment.put("OLLAMA_HOST", ollamaUrl);
            environment.put("QDRANT_URL", qdrantUrl);
            environment.put("AIFACTORY_RAG_ALLOW_REMOTE_SERVICES", Boolean.toString(allowRemoteServices));
            if (qdrantApiKey == null || qdrantApiKey.isBlank()) {
                environment.remove("QDRANT_API_KEY");
            } else {
                environment.put("QDRANT_API_KEY", qdrantApiKey);
            }

            Process process = processBuilder.start();
            if (standardInput != null) {
                try (var input = process.getOutputStream()) {
                    input.write(standardInput.getBytes(StandardCharsets.UTF_8));
                }
            }

            boolean finished = process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    process.waitFor(2, TimeUnit.SECONDS);
                }
                throw new RagEngineTimeoutException("Le moteur RAG a dépassé le délai maximal autorisé.");
            }

            if (process.exitValue() != 0) {
                LOGGER.warn(
                        "Local RAG engine exited with code {}: {}",
                        process.exitValue(),
                        readLimitedText(stderrFile, 1_000)
                );
                throw new IllegalStateException(
                        "Le moteur RAG local a échoué. Vérifiez Ollama, Qdrant et la configuration du modèle."
                );
            }

            long outputSize = Files.size(stdoutFile);
            if (outputSize <= 0 || outputSize > MAX_OUTPUT_BYTES) {
                throw new IllegalStateException("Le résultat du moteur RAG est vide ou trop volumineux.");
            }

            JsonNode result = objectMapper.readTree(Files.readString(stdoutFile));
            if (result == null || !result.isObject()) {
                throw new IllegalStateException("Le moteur RAG a retourné un résultat invalide.");
            }
            return result;
        } finally {
            deleteTemporaryDirectory(temporaryDirectory);
        }
    }

    private String readLimitedText(Path path, int maxLength) throws IOException {
        if (!Files.isRegularFile(path)) return "";
        String text = Files.readString(path).replaceAll("[\\r\\n\\t]+", " ").trim();
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }

    private void deleteTemporaryDirectory(Path directory) {
        if (directory == null || !Files.exists(directory)) return;
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Cleanup is best effort; never hide the index result.
                }
            });
        } catch (IOException ignored) {
            // Cleanup is best effort.
        }
    }

    public static class RagEngineTimeoutException extends RuntimeException {
        public RagEngineTimeoutException(String message) {
            super(message);
        }
    }
}
