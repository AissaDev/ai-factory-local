package com.aifactory.controller;

import com.aifactory.api.model.BaseModelResponse;
import com.aifactory.api.model.RegisterBaseModelRequest;
import com.aifactory.service.model.BaseModelCatalogService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}/models")
public class BaseModelCatalogController {

    private final BaseModelCatalogService modelCatalogService;

    public BaseModelCatalogController(BaseModelCatalogService modelCatalogService) {
        this.modelCatalogService = modelCatalogService;
    }

    @PostMapping
    public ResponseEntity<BaseModelResponse> register(
            @PathVariable UUID projectId,
            @RequestBody RegisterBaseModelRequest request
    ) {
        BaseModelResponse response = modelCatalogService.register(projectId, request);
        return ResponseEntity.created(
                URI.create("/api/projects/" + projectId + "/models/" + response.id())
        ).body(response);
    }

    @GetMapping
    public ResponseEntity<List<BaseModelResponse>> findAll(@PathVariable UUID projectId) {
        return ResponseEntity.ok(modelCatalogService.findAll(projectId));
    }
}
