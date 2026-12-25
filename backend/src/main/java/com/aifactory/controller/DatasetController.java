package com.aifactory.controller;

import com.aifactory.api.dataset.DatasetResponse;
import com.aifactory.api.dataset.DatasetVersionResponse;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.infrastructure.storage.DatasetFileStorage;
import com.aifactory.service.dataset.DatasetService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}/datasets")
public class DatasetController {

    private final DatasetService datasetService;

    public DatasetController(DatasetService datasetService) {
        this.datasetService = datasetService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DatasetResponse> create(
            @PathVariable UUID projectId,
            @RequestParam("name") String name,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "dataClassification", required = false) DataClassification dataClassification,
            @RequestParam("file") MultipartFile file
    ) {
        DatasetResponse response = datasetService.create(
                projectId,
                name,
                description,
                dataClassification,
                file
        );
        return ResponseEntity.created(
                URI.create("/api/projects/" + projectId + "/datasets/" + response.id())
        ).body(response);
    }

    @GetMapping
    public ResponseEntity<List<DatasetResponse>> findAll(@PathVariable UUID projectId) {
        return ResponseEntity.ok(datasetService.findAll(projectId));
    }

    @GetMapping("/{datasetId}/versions")
    public ResponseEntity<List<DatasetVersionResponse>> findVersions(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId
    ) {
        return ResponseEntity.ok(datasetService.findVersions(projectId, datasetId));
    }

    @GetMapping("/{datasetId}/versions/{versionNumber}")
    public ResponseEntity<DatasetVersionResponse> findVersion(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        return ResponseEntity.ok(datasetService.findVersion(projectId, datasetId, versionNumber));
    }

    @GetMapping("/{datasetId}/versions/{versionNumber}/content")
    public ResponseEntity<InputStreamResource> downloadVersion(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        DatasetFileStorage.DownloadedDatasetFile file = datasetService.downloadVersion(
                projectId,
                datasetId,
                versionNumber
        );
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.fileSizeBytes())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.originalFileName(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(file.inputStream()));
    }

    @PostMapping(
            path = "/{datasetId}/versions",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<DatasetVersionResponse> addVersion(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @RequestParam("file") MultipartFile file
    ) {
        DatasetVersionResponse response = datasetService.addVersion(projectId, datasetId, file);
        return ResponseEntity.created(
                URI.create(
                        "/api/projects/" + projectId + "/datasets/" + datasetId
                                + "/versions/" + response.versionNumber()
                )
        ).body(response);
    }
}
