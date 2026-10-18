package com.aifactory.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "model_jobs")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ModelJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String baseModel;
    private String datasetPath;
    private String trainingType;
    private String status;

    private Double currentLoss;
    private Double accuracy;
    private Integer currentEpoch;
    private Integer totalEpochs;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
