package com.aifactory.controller;

import com.aifactory.api.dataset.DatasetPreparationResponse;
import com.aifactory.api.dataset.ReviewDatasetPreparationRequest;
import com.aifactory.service.dataset.DatasetPreparationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}")
public class DatasetPreparationController {

    private final DatasetPreparationService preparationService;

    public DatasetPreparationController(DatasetPreparationService preparationService) {
        this.preparationService = preparationService;
    }

    @PostMapping("/datasets/{datasetId}/versions/{versionNumber}/redactions")
    public ResponseEntity<DatasetPreparationResponse> redactSupportedPii(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        DatasetPreparationResponse response = preparationService.requestEmailPhoneRedaction(
                projectId,
                datasetId,
                versionNumber
        );
        return ResponseEntity.accepted()
                .location(URI.create("/api/projects/" + projectId + "/dataset-preparations/" + response.id()))
                .body(response);
    }

    @GetMapping("/dataset-preparations/{preparationId}")
    public ResponseEntity<DatasetPreparationResponse> findOne(
            @PathVariable UUID projectId,
            @PathVariable UUID preparationId
    ) {
        return ResponseEntity.ok(preparationService.findOne(projectId, preparationId));
    }

    @GetMapping("/datasets/{datasetId}/versions/{versionNumber}/preparations")
    public ResponseEntity<List<DatasetPreparationResponse>> findAllForVersion(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        return ResponseEntity.ok(preparationService.findAllForVersion(projectId, datasetId, versionNumber));
    }

    @PostMapping("/dataset-preparations/{preparationId}/approve")
    public ResponseEntity<DatasetPreparationResponse> approve(
            @PathVariable UUID projectId,
            @PathVariable UUID preparationId,
            @Valid @RequestBody(required = false) ReviewDatasetPreparationRequest request
    ) {
        String comment = request == null ? null : request.comment();
        return ResponseEntity.ok(preparationService.approve(projectId, preparationId, comment));
    }

    @PostMapping("/dataset-preparations/{preparationId}/reject")
    public ResponseEntity<DatasetPreparationResponse> reject(
            @PathVariable UUID projectId,
            @PathVariable UUID preparationId,
            @Valid @RequestBody(required = false) ReviewDatasetPreparationRequest request
    ) {
        String comment = request == null ? null : request.comment();
        return ResponseEntity.ok(preparationService.reject(projectId, preparationId, comment));
    }
}
