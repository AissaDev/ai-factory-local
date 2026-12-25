package com.aifactory.api.rag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RagSearchRequest(
        @NotBlank @Size(max = 4_000) String query,
        @Min(1) @Max(20) Integer limit
) {
    public int normalizedLimit() {
        return limit == null ? 5 : Math.max(1, Math.min(20, limit));
    }
}
