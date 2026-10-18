package com.aifactory.service;

import com.aifactory.model.ModelJob;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TrainingExecutionService {

    private final Map<Long, ModelJob> activeJobs = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public TrainingExecutionService() {
        ModelJob initialJob = ModelJob.builder()
                .id(1L)
                .name("Neural_Optim_v3")
                .baseModel("Llama-3-8B")
                .datasetPath("/data/company_docs.csv")
                .trainingType("FINE_TUNING_LORA")
                .status("COMPLETED")
                .currentLoss(0.035)
                .accuracy(98.6)
                .currentEpoch(25)
                .totalEpochs(25)
                .createdAt(LocalDateTime.now())
                .build();
        activeJobs.put(initialJob.getId(), initialJob);
    }

    public List<ModelJob> getAllJobs() {
        return new ArrayList<>(activeJobs.values());
    }

    public ModelJob submitJob(String name, String baseModel, String datasetPath, Integer epochs) {
        Long jobId = System.currentTimeMillis();
        ModelJob job = ModelJob.builder()
                .id(jobId)
                .name(name)
                .baseModel(baseModel)
                .datasetPath(datasetPath)
                .trainingType("FINE_TUNING_LORA")
                .status("STARTING")
                .currentLoss(0.100)
                .accuracy(70.0)
                .currentEpoch(0)
                .totalEpochs(epochs != null ? epochs : 10)
                .createdAt(LocalDateTime.now())
                .build();

        activeJobs.put(jobId, job);
        runPythonTrainingAsync(job);
        return job;
    }

    @Async
    public void runPythonTrainingAsync(ModelJob job) {
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(
                    "python", "ai-engine/scripts/train_local.py",
                    "--model", job.getBaseModel(),
                    "--dataset", job.getDatasetPath(),
                    "--epochs", String.valueOf(job.getTotalEpochs())
            );
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("PROGRESS:")) {
                        String jsonPart = line.substring(9);
                        Map<String, Object> metrics = objectMapper.readValue(jsonPart, Map.class);

                        job.setCurrentEpoch((Integer) metrics.get("epoch"));
                        job.setCurrentLoss(((Number) metrics.get("loss")).doubleValue());
                        job.setAccuracy(((Number) metrics.get("accuracy")).doubleValue());
                        job.setStatus((String) metrics.get("status"));
                        job.setUpdatedAt(LocalDateTime.now());
                    }
                }
            }
            process.waitFor();
        } catch (Exception e) {
            job.setStatus("FAILED");
            job.setUpdatedAt(LocalDateTime.now());
        }
    }
}
