package com.aifactory.service.dataset;

import com.aifactory.domain.dataset.DatasetAnalysis;
import com.aifactory.domain.dataset.DatasetAnalysisStatus;
import com.aifactory.infrastructure.storage.DatasetFileStorage;
import com.aifactory.repository.dataset.DatasetAnalysisRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Component
public class DatasetAnalysisWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatasetAnalysisWorker.class);
    private static final long MAX_PROFILE_OUTPUT_BYTES = 2L * 1024 * 1024;

    private final DatasetAnalysisRepository analysisRepository;
    private final DatasetFileStorage fileStorage;
    private final ObjectMapper objectMapper;
    private final String pythonExecutable;
    private final Path scriptsDirectory;
    private final Duration timeout;

    public DatasetAnalysisWorker(
            DatasetAnalysisRepository analysisRepository,
            DatasetFileStorage fileStorage,
            ObjectMapper objectMapper,
            @Value("${aifactory.ai-engine.python-executable:python}") String pythonExecutable,
            @Value("${aifactory.ai-engine.scripts-path:../ai-engine/scripts}") String scriptsDirectory,
            @Value("${aifactory.ai-engine.dataset-profile-timeout-seconds:120}") long timeoutSeconds
    ) {
        this.analysisRepository = analysisRepository;
        this.fileStorage = fileStorage;
        this.objectMapper = objectMapper;
        this.pythonExecutable = pythonExecutable;
        this.scriptsDirectory = Path.of(scriptsDirectory).toAbsolutePath().normalize();
        this.timeout = Duration.ofSeconds(Math.max(5, timeoutSeconds));
    }

    @Async("datasetAnalysisExecutor")
    public void execute(UUID analysisId) {
        DatasetAnalysis analysis = analysisRepository.findById(analysisId).orElse(null);
        if (analysis == null || analysis.getStatus() != DatasetAnalysisStatus.QUEUED) {
            return;
        }

        Path temporaryDirectory = null;
        try {
            String storageKey = analysisRepository.findStorageKeyByAnalysisId(analysisId)
                    .orElseThrow(() -> new IllegalStateException("La référence du fichier source est introuvable."));
            analysis.markRunning();
            analysis = analysisRepository.save(analysis);

            Path script = scriptsDirectory.resolve("profile_dataset.py").normalize();
            if (!script.startsWith(scriptsDirectory) || !Files.isRegularFile(script)) {
                throw new IllegalStateException("Le script local de profilage est introuvable.");
            }

            Path inputFile = fileStorage.resolveForRead(storageKey);
            temporaryDirectory = Files.createTempDirectory("aifactory-dataset-profile-");
            Path stdoutFile = temporaryDirectory.resolve("profile.json");
            Path stderrFile = temporaryDirectory.resolve("worker-error.log");

            Process process = new ProcessBuilder(
                    pythonExecutable,
                    script.toString(),
                    "--file",
                    inputFile.toString()
            )
                    .directory(scriptsDirectory.toFile())
                    .redirectOutput(stdoutFile.toFile())
                    .redirectError(stderrFile.toFile())
                    .start();

            boolean finished = process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    process.waitFor(2, TimeUnit.SECONDS);
                }
                markTimedOut(analysisId);
                return;
            }

            if (process.exitValue() != 0) {
                LOGGER.warn(
                        "Dataset profile worker {} exited with code {}: {}",
                        analysisId,
                        process.exitValue(),
                        readLimitedText(stderrFile, 1_000)
                );
                markFailed(
                        analysisId,
                        "Le moteur de profilage a rencontré une erreur. Vérifiez le format et l'encodage du fichier."
                );
                return;
            }

            long outputSize = Files.size(stdoutFile);
            if (outputSize <= 0 || outputSize > MAX_PROFILE_OUTPUT_BYTES) {
                throw new IllegalStateException("Le résultat du profilage est vide ou dépasse la taille maximale.");
            }

            String profileJson = Files.readString(stdoutFile);
            JsonNode profile = objectMapper.readTree(profileJson);
            if (profile == null
                    || !profile.isObject()
                    || !profile.hasNonNull("schemaVersion")
                    || !profile.hasNonNull("format")
                    || !profile.hasNonNull("piiDetection")) {
                throw new IllegalStateException("Le moteur Python a retourné un profil incomplet.");
            }

            DatasetAnalysis completed = analysisRepository.findById(analysisId).orElseThrow();
            completed.markSucceeded(profile.toString());
            analysisRepository.save(completed);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Dataset profile worker {} was interrupted", analysisId);
            markFailed(analysisId, "Le traitement a été interrompu.");
        } catch (Exception exception) {
            LOGGER.error("Dataset profile worker {} failed", analysisId, exception);
            markFailed(analysisId, "Le profilage local a échoué. Vérifiez la configuration du moteur et les journaux techniques.");
        } finally {
            deleteTemporaryDirectory(temporaryDirectory);
        }
    }

    private void markFailed(UUID analysisId, String message) {
        analysisRepository.findById(analysisId).ifPresent(analysis -> {
            analysis.markFailed(message);
            analysisRepository.save(analysis);
        });
    }

    private void markTimedOut(UUID analysisId) {
        analysisRepository.findById(analysisId).ifPresent(analysis -> {
            analysis.markTimedOut();
            analysisRepository.save(analysis);
        });
    }

    private String readLimitedText(Path path, int maxLength) throws IOException {
        if (!Files.isRegularFile(path)) {
            return "";
        }
        String text = Files.readString(path);
        String sanitized = text.replaceAll("[\\r\\n\\t]+", " ").trim();
        return sanitized.length() > maxLength ? sanitized.substring(0, maxLength) : sanitized;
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
                    // Temporary-file cleanup must not overwrite the job's final status.
                }
            });
        } catch (IOException ignored) {
            // Temporary-file cleanup is best effort.
        }
    }
}
