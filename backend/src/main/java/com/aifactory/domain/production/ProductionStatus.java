package com.aifactory.domain.production;

public enum ProductionStatus {
    DRAFT,
    ANALYZING,
    PLAN_READY,
    WAITING_APPROVAL,
    PREPARING_DATA,
    ENRICHING_DATA,
    TRAINING,
    BUILDING_RAG,
    EVALUATING,
    READY_FOR_REVIEW,
    PUBLISHED,
    BLOCKED,
    FAILED,
    CANCELLED,
    REJECTED
}
