package com.aifactory.api.model;

import com.aifactory.domain.model.ModelSourceType;

public record RegisterBaseModelRequest(
        String displayName,
        String modelReference,
        ModelSourceType sourceType,
        String licenseIdentifier
) {
}
