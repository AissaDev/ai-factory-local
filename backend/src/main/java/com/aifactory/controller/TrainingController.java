package com.aifactory.controller;

import com.aifactory.model.ModelJob;
import com.aifactory.service.TrainingExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/training")
@RequiredArgsConstructor
public class TrainingController {

    private final TrainingExecutionService trainingExecutionService;

    @GetMapping("/jobs")
    public ResponseEntity<List<ModelJob>> getAllJobs() {
        return ResponseEntity.ok(trainingExecutionService.getAllJobs());
    }

    @PostMapping("/start")
    public ResponseEntity<ModelJob> startTraining(@RequestBody ModelJob jobRequest) {
        ModelJob createdJob = trainingExecutionService.submitJob(
                jobRequest.getName(),
                jobRequest.getBaseModel() != null ? jobRequest.getBaseModel() : "Llama-3-8B",
                jobRequest.getDatasetPath() != null ? jobRequest.getDatasetPath() : "/data/dataset.json",
                jobRequest.getTotalEpochs() != null ? jobRequest.getTotalEpochs() : 10
        );
        return ResponseEntity.ok(createdJob);
    }
}
