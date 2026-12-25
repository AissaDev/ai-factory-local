package com.aifactory.service.rag;

import com.aifactory.domain.rag.RagIndexStatus;
import com.aifactory.repository.rag.RagIndexRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class RagIndexFailureService {

    private final RagIndexRepository indexRepository;

    public RagIndexFailureService(RagIndexRepository indexRepository) {
        this.indexRepository = indexRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failIfQueued(UUID indexId, String message) {
        indexRepository.findById(indexId).ifPresent(index -> {
            if (index.getStatus() == RagIndexStatus.QUEUED) {
                index.markFailed(message);
                indexRepository.save(index);
            }
        });
    }
}
