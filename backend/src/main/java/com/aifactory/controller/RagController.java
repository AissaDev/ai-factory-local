package com.aifactory.controller;

import com.aifactory.api.rag.RagAnswerResponse;
import com.aifactory.api.rag.RagIndexResponse;
import com.aifactory.api.rag.RagSearchRequest;
import com.aifactory.api.rag.RagSearchResponse;
import com.aifactory.service.rag.RagAnswerService;
import com.aifactory.service.rag.RagIndexService;
import com.aifactory.service.rag.RagSearchService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}")
public class RagController {

    private final RagIndexService indexService;
    private final RagSearchService searchService;
    private final RagAnswerService answerService;

    public RagController(
            RagIndexService indexService,
            RagSearchService searchService,
            RagAnswerService answerService
    ) {
        this.indexService = indexService;
        this.searchService = searchService;
        this.answerService = answerService;
    }

    @PostMapping("/datasets/{datasetId}/versions/{versionNumber}/rag-indexes")
    public ResponseEntity<RagIndexResponse> requestIndex(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        RagIndexResponse response = indexService.requestIndex(projectId, datasetId, versionNumber);
        HttpStatus status = response.status() == com.aifactory.domain.rag.RagIndexStatus.SUCCEEDED
                ? HttpStatus.OK
                : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status)
                .location(URI.create("/api/projects/" + projectId + "/rag-indexes/" + response.id()))
                .body(response);
    }

    @GetMapping("/rag-indexes/{indexId}")
    public ResponseEntity<RagIndexResponse> findIndex(
            @PathVariable UUID projectId,
            @PathVariable UUID indexId
    ) {
        return ResponseEntity.ok(indexService.findOne(projectId, indexId));
    }

    @GetMapping("/datasets/{datasetId}/versions/{versionNumber}/rag-indexes")
    public ResponseEntity<List<RagIndexResponse>> findAllForVersion(
            @PathVariable UUID projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber
    ) {
        return ResponseEntity.ok(indexService.findAllForVersion(projectId, datasetId, versionNumber));
    }

    @PostMapping("/rag-search")
    public ResponseEntity<RagSearchResponse> search(
            @PathVariable UUID projectId,
            @Valid @RequestBody RagSearchRequest request
    ) {
        return ResponseEntity.ok(searchService.search(projectId, request));
    }

    @PostMapping("/rag-answer")
    public ResponseEntity<RagAnswerResponse> answer(
            @PathVariable UUID projectId,
            @Valid @RequestBody RagSearchRequest request
    ) {
        return ResponseEntity.ok(answerService.answer(projectId, request));
    }
}
