package com.aifactory.controller;

import com.aifactory.domain.dataset.DatasetTransformationType;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.rag.RagIndex;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import com.aifactory.repository.project.AIProjectRepository;
import com.aifactory.repository.rag.RagIndexRepository;
import com.aifactory.service.rag.RagCollectionNames;
import com.aifactory.service.rag.RagEngineClient;
import com.aifactory.service.rag.RagIndexWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:aifactory-rag-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.h2.console.enabled=false",
        "aifactory.storage.datasets-path=target/rag-test-datasets",
        "aifactory.rag.embedding-model=embeddinggemma",
        "aifactory.rag.chat-model=llama3",
        "aifactory.ai-engine.scripts-path=../ai-engine/scripts"
})
class RagApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AIProjectRepository projectRepository;

    @Autowired
    private DatasetRepository datasetRepository;

    @Autowired
    private DatasetVersionRepository versionRepository;

    @Autowired
    private RagIndexRepository indexRepository;

    @MockBean
    private RagIndexWorker worker;

    @MockBean
    private RagEngineClient ragEngineClient;

    @BeforeEach
    void cleanDatabase() {
        indexRepository.deleteAll();
        for (var dataset : datasetRepository.findAll()) {
            versionRepository.findAllByDataset_IdOrderByVersionNumberDesc(dataset.getId())
                    .forEach(versionRepository::delete);
        }
        datasetRepository.deleteAll();
        projectRepository.deleteAll();
    }

    @Test
    void queuesAProjectScopedRagIndexAndExposesItsState() throws Exception {
        String projectId = createProject();
        String datasetId = createDataset(projectId);

        MvcResult queued = mockMvc.perform(post(
                                "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/rag-indexes",
                                projectId,
                                datasetId,
                                1
                        ))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.embeddingModel").value("embeddinggemma"))
                .andExpect(jsonPath("$.datasetVersionId").isNotEmpty())
                .andReturn();

        JsonNode response = objectMapper.readTree(queued.getResponse().getContentAsString());
        UUID indexId = UUID.fromString(response.get("id").asText());

        verify(worker).execute(indexId);

        mockMvc.perform(post(
                                "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/rag-indexes",
                                projectId,
                                datasetId,
                                1
                        ))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(indexId.toString()));
        verify(worker, org.mockito.Mockito.times(1)).execute(indexId);

        mockMvc.perform(get("/api/projects/{projectId}/rag-indexes/{indexId}", projectId, indexId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(indexId.toString()))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.fileName").value("faq.csv"));

        assertThat(indexRepository.findById(indexId)).isPresent();
    }

    @Test
    void refusesToIndexPreparedDatasetUntilItIsApproved() throws Exception {
        String projectId = createProject();
        String datasetId = createDataset(projectId);
        var dataset = datasetRepository.findById(UUID.fromString(datasetId)).orElseThrow();
        var sourceVersion = versionRepository.findByDataset_IdAndVersionNumber(dataset.getId(), 1).orElseThrow();

        DatasetVersion prepared = DatasetVersion.prepared(
                UUID.randomUUID(),
                dataset,
                2,
                "faq-prepared.csv",
                "text/csv",
                24,
                "b".repeat(64),
                projectId + "/prepared-version.csv",
                sourceVersion,
                DatasetTransformationType.REDACT_EMAIL_PHONE.name(),
                "{}"
        );
        versionRepository.save(prepared);

        mockMvc.perform(post(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/rag-indexes",
                        projectId,
                        datasetId,
                        2
                ))
                .andExpect(status().isConflict());

        assertThat(indexRepository.count()).isZero();
        verifyNoInteractions(worker);
    }

    @Test
    void returnsNoHitsWhenProjectHasNoSuccessfulRagIndexes() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/rag-search", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "Quelle est la politique locale ?",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.embeddingModel").value("embeddinggemma"))
                .andExpect(jsonPath("$.hits").isArray())
                .andExpect(jsonPath("$.hits.length()").value(0));

        verifyNoInteractions(worker);
    }

    @Test
    void returnsAbstentionWhenThereAreNoSuccessfulIndexes() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/rag-answer", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "Question sans source",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andExpect(jsonPath("$.citations.length()").value(0))
                .andExpect(jsonPath("$.answer").value("Je ne trouve pas cette information dans les documents indexés."));

        verifyNoInteractions(ragEngineClient);
    }

    @Test
    void returnsAnAnswerWithValidatedSourceCitationForProjectIndexes() throws Exception {
        String projectId = createProject();
        String datasetId = createDataset(projectId);
        UUID projectUuid = UUID.fromString(projectId);
        var project = projectRepository.findById(projectUuid).orElseThrow();
        var dataset = datasetRepository.findById(UUID.fromString(datasetId)).orElseThrow();
        var version = versionRepository.findByDataset_IdAndVersionNumber(dataset.getId(), 1).orElseThrow();

        RagIndex index = RagIndex.queued(
                project,
                version,
                "embeddinggemma",
                RagCollectionNames.forProject(projectUuid, "embeddinggemma")
        );
        index.markRunning();
        index.markSucceeded(2, 768);
        indexRepository.save(index);

        String query = "Où sont stockées les données clients ?";
        when(ragEngineClient.answer(
                eq(projectUuid),
                anyString(),
                anyList(),
                eq(query),
                eq(5),
                eq("embeddinggemma"),
                eq("llama3")
        )).thenReturn(objectMapper.readTree("""
                {
                  "answer": "Les données sont conservées sur le serveur local [S1].",
                  "grounded": true,
                  "chatModel": "llama3",
                  "citations": [
                    {
                      "id": "S1",
                      "content": "Les données clients sont conservées sur le serveur local.",
                      "fileName": "faq.csv",
                      "versionNumber": 1,
                      "sourceLocator": "row:2",
                      "score": 0.91,
                      "datasetId": "%s",
                      "datasetVersionId": "%s",
                      "chunkIndex": 0
                    }
                  ]
                }
                """.formatted(datasetId, version.getId())));

        mockMvc.perform(post("/api/projects/{projectId}/rag-answer", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "query", query,
                                "limit", 5
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.chatModel").value("llama3"))
                .andExpect(jsonPath("$.answer").value("Les données sont conservées sur le serveur local [S1]."))
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andExpect(jsonPath("$.citations[0].id").value("S1"))
                .andExpect(jsonPath("$.citations[0].fileName").value("faq.csv"))
                .andExpect(jsonPath("$.citations[0].sourceLocator").value("row:2"));
    }

    @Test
    void abstainsWhenCitationListDoesNotMatchInlineMarkers() throws Exception {
        String projectId = createProject();
        String datasetId = createDataset(projectId);
        UUID projectUuid = UUID.fromString(projectId);
        var project = projectRepository.findById(projectUuid).orElseThrow();
        var dataset = datasetRepository.findById(UUID.fromString(datasetId)).orElseThrow();
        var version = versionRepository.findByDataset_IdAndVersionNumber(dataset.getId(), 1).orElseThrow();

        RagIndex index = RagIndex.queued(
                project,
                version,
                "embeddinggemma",
                RagCollectionNames.forProject(projectUuid, "embeddinggemma")
        );
        index.markRunning();
        index.markSucceeded(1, 768);
        indexRepository.save(index);

        String query = "Où sont stockées les données ?";
        when(ragEngineClient.answer(
                eq(projectUuid),
                anyString(),
                anyList(),
                eq(query),
                eq(5),
                eq("embeddinggemma"),
                eq("llama3")
        )).thenReturn(objectMapper.readTree("""
                {
                  "answer": "Les données sont sur le serveur local.",
                  "grounded": true,
                  "chatModel": "llama3",
                  "citations": [
                    {
                      "id": "S1",
                      "content": "Les données sont sur le serveur local.",
                      "fileName": "faq.csv",
                      "versionNumber": 1,
                      "sourceLocator": "row:2",
                      "score": 0.9,
                      "datasetId": "%s",
                      "datasetVersionId": "%s",
                      "chunkIndex": 0
                    }
                  ]
                }
                """.formatted(datasetId, version.getId())));

        mockMvc.perform(post("/api/projects/{projectId}/rag-answer", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "query", query,
                                "limit", 5
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andExpect(jsonPath("$.citations.length()").value(0))
                .andExpect(jsonPath("$.answer").value("Je ne trouve pas cette information dans les documents indexés."));
    }

    private String createProject() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Projet RAG isolé",
                                  "description": "Test d'intégration"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createDataset(String projectId) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "faq.csv",
                "text/csv",
                "question,answer\nOù sont stockées les données ?,Sur le serveur local\n".getBytes()
        );
        MvcResult result = mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(file)
                        .param("name", "FAQ locale"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
