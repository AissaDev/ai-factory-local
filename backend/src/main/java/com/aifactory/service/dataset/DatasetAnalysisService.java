package com.aifactory.service.dataset;

import com.aifactory.api.dataset.DatasetAnalysisResponse;
import com.aifactory.domain.dataset.DatasetAnalysis;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.repository.dataset.DatasetAnalysisRepository;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class DatasetAnalysisService {

    private final DatasetRepository datasetRepository;
    private final DatasetVersionRepository versionRepository;
    private final DatasetAnalysisRepository analysisRepository;
    private final DatasetAnalysisWorker worker;
    private final ObjectMapper objectMapper;

    public DatasetAnalysisService(
            DatasetRepository datasetRepository,
            DatasetVersionRepository versionRepository,
            DatasetAnalysisRepository analysisRepository,
            DatasetAnalysisWorker worker,
            ObjectMapper objectMapper
    ) {
        this.datasetRepository = datasetRepository;
        this.versionRepository = versionRepository;
        this.analysisRepository = analysisRepository;
        this.worker = worker;
        this.objectMapper = objectMapper;
    }

    public DatasetAnalysisResponse requestProfile(UUID projectId, UUID datasetId, int versionNumber) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));

        DatasetVersion version = versionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable."
                ));

        DatasetAnalysis saved = analysisRepository.save(DatasetAnalysis.queued(version));
        try {
            worker.execute(saved.getId());
        } catch (TaskRejectedException exception) {
            saved.markFailed("La file locale d'analyses est saturée. Réessayez plus tard.");
            saved = analysisRepository.save(saved);
        }

        return DatasetAnalysisResponse.from(saved, objectMapper);
    }

    public DatasetAnalysisResponse findOne(UUID projectId, UUID analysisId) {
        return analysisRepository.findByIdAndDatasetVersion_Dataset_Project_Id(analysisId, projectId)
                .map(analysis -> DatasetAnalysisResponse.from(analysis, objectMapper))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Analyse de dataset introuvable pour ce projet."
                ));
    }

    public List<DatasetAnalysisResponse> findAllForVersion(
            UUID projectId,
            UUID datasetId,
            int versionNumber
    ) {
        datasetRepository.findByIdAndProject_Id(datasetId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Dataset introuvable pour ce projet."
                ));
        DatasetVersion version = versionRepository.findByDataset_IdAndVersionNumber(datasetId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Version de dataset introuvable."
                ));

        return analysisRepository.findAllByDatasetVersion_IdOrderByCreatedAtDesc(version.getId())
                .stream()
                .map(analysis -> DatasetAnalysisResponse.from(analysis, objectMapper))
                .toList();
    }
}
