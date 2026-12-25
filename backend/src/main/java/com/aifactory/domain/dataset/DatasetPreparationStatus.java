package com.aifactory.domain.dataset;

public enum DatasetPreparationStatus {
    QUEUED,
    RUNNING,
    READY_FOR_REVIEW,
    APPROVED,
    REJECTED,
    FAILED,
    TIMED_OUT
}
