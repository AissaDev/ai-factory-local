package com.aifactory.service.dataset;

import com.aifactory.domain.dataset.DatasetPreparation;
import com.aifactory.domain.dataset.DatasetPreparationStatus;
import com.aifactory.repository.dataset.DatasetPreparationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class DatasetPreparationClaimService {

    private final DatasetPreparationRepository preparationRepository;

    public DatasetPreparationClaimService(DatasetPreparationRepository preparationRepository) {
        this.preparationRepository = preparationRepository;
    }

    @Transactional
    public boolean claim(UUID preparationId) {
        DatasetPreparation preparation = preparationRepository.findByIdForUpdate(preparationId).orElse(null);
        if (preparation == null || preparation.getStatus() != DatasetPreparationStatus.QUEUED) {
            return false;
        }
        preparation.markRunning();
        preparationRepository.save(preparation);
        return true;
    }
}
