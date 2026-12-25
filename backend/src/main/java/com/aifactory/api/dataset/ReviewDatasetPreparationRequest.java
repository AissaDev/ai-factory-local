package com.aifactory.api.dataset;

import jakarta.validation.constraints.Size;

public record ReviewDatasetPreparationRequest(
        @Size(max = 1_000) String comment
) {
}
