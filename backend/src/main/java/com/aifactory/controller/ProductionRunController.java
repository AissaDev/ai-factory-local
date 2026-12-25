package com.aifactory.controller;

import com.aifactory.api.production.CreateProductionRunRequest;
import com.aifactory.api.production.ProductionRunResponse;
import com.aifactory.service.production.ProductionRunService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}/production-runs")
public class ProductionRunController {

    private final ProductionRunService productionRunService;

    public ProductionRunController(ProductionRunService productionRunService) {
        this.productionRunService = productionRunService;
    }

    @PostMapping
    public ResponseEntity<ProductionRunResponse> create(
            @PathVariable UUID projectId,
            @Valid @RequestBody CreateProductionRunRequest request
    ) {
        ProductionRunResponse response = productionRunService.create(projectId, request);
        return ResponseEntity.created(
                URI.create("/api/projects/" + projectId + "/production-runs/" + response.id())
        ).body(response);
    }

    @GetMapping
    public ResponseEntity<List<ProductionRunResponse>> findAll(@PathVariable UUID projectId) {
        return ResponseEntity.ok(productionRunService.findAllForProject(projectId));
    }

    @GetMapping("/{runId}")
    public ResponseEntity<ProductionRunResponse> findOne(
            @PathVariable UUID projectId,
            @PathVariable UUID runId
    ) {
        return ResponseEntity.ok(productionRunService.findOne(projectId, runId));
    }
}
