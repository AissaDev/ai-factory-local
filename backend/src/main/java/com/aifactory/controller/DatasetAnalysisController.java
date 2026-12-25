package com.aifactory.controller;

import com.aifactory.api.dataset.DatasetAnalysisResponse;
import com.aifactory.service.dataset.DatasetAnalysisService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}")
public class DatasetAnalysisController {

    private final DatasetAnalysisService analysisService;

    public DatasetAnalysisController(DatasetAnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @PostMapping("/datasets/{datasetId}/versions/{versionNumber}/profile")
    public ResponseEntity<DatasetAnalysisResponse> requestProfile(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        DatasetAnalysisResponse response = analysisService.requestProfile(projectId, datasetId, versionNumber);
        return ResponseEntity.accepted()
                .location(URI.create("/api/projects/" + projectId + "/dataset-analyses/" + response.id()))
                .body(response);
    }

    @GetMapping("/dataset-analyses/{analysisId}")
    public ResponseEntity<DatasetAnalysisResponse> findOne(
            @PathVariable UUID projectId,
            @PathVariable UUID analysisId
    ) {
        return ResponseEntity.ok(analysisService.findOne(projectId, analysisId));
    }

    @GetMapping("/datasets/{datasetId}/versions/{versionNumber}/analyses")
    public ResponseEntity<List<DatasetAnalysisResponse>> findAllForVersion(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        return ResponseEntity.ok(analysisService.findAllForVersion(projectId, datasetId, versionNumber));
    }
}
