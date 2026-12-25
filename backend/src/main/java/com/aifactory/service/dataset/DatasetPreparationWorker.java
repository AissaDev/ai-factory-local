package com.aifactory.service.dataset;

import com.aifactory.domain.dataset.DatasetPreparationStatus;
import com.aifactory.domain.dataset.DatasetTransformationType;
import com.aifactory.infrastructure.storage.DatasetFileStorage;
import com.aifactory.repository.dataset.DatasetPreparationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Component
public class DatasetPreparationWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatasetPreparationWorker.class);
    private static final long MAX_OUTPUT_BYTES = 2L * 1024 * 1024;
    private static final long MAX_DATASET_BYTES = 50L * 1024 * 1024;

    private final DatasetPreparationRepository preparationRepository;
    private final DatasetFileStorage fileStorage;
    private final DatasetPreparationCompletionService completionService;
    private final ObjectMapper objectMapper;
    private final String pythonExecutable;
    private final Path scriptsDirectory;
    private final Duration timeout;

    public DatasetPreparationWorker(
            DatasetPreparationRepository preparationRepository,
            DatasetFileStorage fileStorage,
            DatasetPreparationCompletionService completionService,
            ObjectMapper objectMapper,
            @Value("${aifactory.ai-engine.python-executable:python}") String pythonExecutable,
            @Value("${aifactory.ai-engine.scripts-path:../ai-engine/scripts}") String scriptsDirectory,
            @Value("${aifactory.ai-engine.dataset-preparation-timeout-seconds:120}") long timeoutSeconds
    ) {
        this.preparationRepository = preparationRepository;
        this.fileStorage = fileStorage;
        this.completionService = completionService;
        this.objectMapper = objectMapper;
        this.pythonExecutable = pythonExecutable;
        this.scriptsDirectory = Path.of(scriptsDirectory).toAbsolutePath().normalize();
        this.timeout = Duration.ofSeconds(Math.max(5, timeoutSeconds));
    }

    @Async("datasetPreparationExecutor")
    public void execute(UUID preparationId) {
        int claimed = preparationRepository.claimQueued(
                preparationId,
                DatasetPreparationStatus.QUEUED,
                DatasetPreparationStatus.RUNNING,
                Instant.now()
        );
        if (claimed != 1) {
            return;
        }

        Path temporaryDirectory = null;
        Process process = null;
        try {
            String storageKey = preparationRepository.findSourceStorageKeyByPreparationId(preparationId)
                    .orElseThrow(() -> new IllegalStateException("La référence du dataset source est introuvable."));
            Path script = scriptsDirectory.resolve("prepare_dataset.py").normalize();
            if (!script.startsWith(scriptsDirectory) || !Files.isRegularFile(script)) {
                throw new IllegalStateException("Le script local de préparation est introuvable.");
            }

            Path inputFile = fileStorage.resolveForRead(storageKey);
            temporaryDirectory = Files.createTempDirectory("aifactory-dataset-preparation-");
            Path outputFile = temporaryDirectory.resolve("prepared-output");
            Path summaryFile = temporaryDirectory.resolve("summary.json");
            Path errorFile = temporaryDirectory.resolve("worker-error.log");

            process = new ProcessBuilder(
                    pythonExecutable,
                    script.toString(),
                    "--file",
                    inputFile.toString(),
                    "--output",
                    outputFile.toString()
            )
                    .directory(scriptsDirectory.toFile())
                    .redirectOutput(summaryFile.toFile())
                    .redirectError(errorFile.toFile())
                    .start();

            boolean finished = process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    process.waitFor(2, TimeUnit.SECONDS);
                }
                markTimedOut(preparationId);
                return;
            }

            if (process.exitValue() != 0) {
                LOGGER.warn(
                        "Dataset preparation worker {} exited with code {}: {}",
                        preparationId,
                        process.exitValue(),
                        readLimitedText(errorFile, 1_000)
                );
                markFailed(
                        preparationId,
                        "La préparation locale a échoué. Vérifiez le format et l'encodage du dataset."
                );
                return;
            }

            long summarySize = Files.size(summaryFile);
            if (summarySize <= 0 || summarySize > MAX_OUTPUT_BYTES) {
                throw new IllegalStateException("Le résumé de préparation est vide ou dépasse la taille maximale.");
            }

            long outputSize = Files.size(outputFile);
            if (outputSize <= 0 || outputSize > MAX_DATASET_BYTES) {
                throw new IllegalStateException("Le fichier préparé est vide ou dépasse la limite de 50 Mo.");
            }

            String summaryJson = Files.readString(summaryFile);
            JsonNode summary = objectMapper.readTree(summaryJson);
            String expectedSha256 = summary == null ? null : summary.path("outputSha256").asText(null);
            if (summary == null
                    || !summary.isObject()
                    || !summary.hasNonNull("schemaVersion")
                    || !summary.hasNonNull("transformationType")
                    || !summary.hasNonNull("reviewRequired")
                    || !summary.path("reviewRequired").asBoolean(false)
                    || !DatasetTransformationType.REDACT_EMAIL_PHONE.name()
                    .equals(summary.path("transformationType").asText())
                    || expectedSha256 == null
                    || !expectedSha256.matches("[a-fA-F0-9]{64}")) {
                throw new IllegalStateException("Le moteur Python a retourné un résumé de préparation invalide.");
            }

            completionService.complete(preparationId, outputFile, summary.toString(), expectedSha256);
        } catch (InterruptedException exception) {
            terminateProcess(process);
            Thread.currentThread().interrupt();
            LOGGER.warn("Dataset preparation worker {} was interrupted", preparationId);
            markFailed(preparationId, "La préparation a été interrompue.");
        } catch (Exception exception) {
            terminateProcess(process);
            LOGGER.error("Dataset preparation worker {} failed", preparationId, exception);
            markFailed(
                    preparationId,
                    "La préparation locale a échoué. Vérifiez la configuration du moteur et les journaux techniques."
            );
        } finally {
            deleteTemporaryDirectory(temporaryDirectory);
        }
    }

    private void terminateProcess(Process process) {
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
            try {
                process.waitFor(2, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void markFailed(UUID preparationId, String message) {
        preparationRepository.findById(preparationId).ifPresent(preparation -> {
            if (preparation.getStatus() == DatasetPreparationStatus.RUNNING
                    || preparation.getStatus() == DatasetPreparationStatus.QUEUED) {
                preparation.markFailed(message);
                preparationRepository.save(preparation);
            }
        });
    }

    private void markTimedOut(UUID preparationId) {
        preparationRepository.findById(preparationId).ifPresent(preparation -> {
            if (preparation.getStatus() == DatasetPreparationStatus.RUNNING) {
                preparation.markTimedOut();
                preparationRepository.save(preparation);
            }
        });
    }

    private String readLimitedText(Path path, int maxLength) throws IOException {
        if (!Files.isRegularFile(path)) {
            return "";
        }
        String text = Files.readString(path).replaceAll("[\\r\\n\\t]+", " ").trim();
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }

    private void deleteTemporaryDirectory(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Temporary-file cleanup must not overwrite the preparation's final status.
                }
            });
        } catch (IOException ignored) {
            // Temporary-file cleanup is best effort.
        }
    }
}
