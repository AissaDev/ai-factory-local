package com.aifactory.api.dataset;

import com.aifactory.domain.dataset.DatasetAnalysis;
import com.aifactory.domain.dataset.DatasetAnalysisStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

public record DatasetAnalysisResponse(
        UUID id,
        UUID datasetVersionId,
        DatasetAnalysisStatus status,
        JsonNode profile,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt
) {
    public static DatasetAnalysisResponse from(DatasetAnalysis analysis, ObjectMapper objectMapper) {
        JsonNode profile = null;
        if (analysis.getProfileJson() != null) {
            try {
                profile = objectMapper.readTree(analysis.getProfileJson());
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Le résultat du profilage stocké n'est pas un JSON valide.", exception);
            }
        }

        return new DatasetAnalysisResponse(
                analysis.getId(),
                analysis.getDatasetVersion().getId(),
                analysis.getStatus(),
                profile,
                analysis.getErrorMessage(),
                analysis.getCreatedAt(),
                analysis.getUpdatedAt(),
                analysis.getStartedAt(),
                analysis.getCompletedAt()
        );
    }
}
