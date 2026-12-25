package com.aifactory.controller;

import com.aifactory.repository.dataset.DatasetAnalysisRepository;
import com.aifactory.repository.dataset.DatasetPreparationRepository;
import com.aifactory.repository.dataset.DatasetRepository;
import com.aifactory.repository.dataset.DatasetVersionRepository;
import com.aifactory.repository.model.BaseModelReferenceRepository;
import com.aifactory.repository.production.ProductionRunRepository;
import com.aifactory.repository.project.AIProjectRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:aifactory-domain-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.h2.console.enabled=false",
        "aifactory.storage.datasets-path=target/test-datasets",
        "aifactory.ai-engine.python-executable=python",
        "aifactory.ai-engine.scripts-path=../ai-engine/scripts",
        "aifactory.ai-engine.dataset-profile-timeout-seconds=30",
        "aifactory.ai-engine.dataset-preparation-timeout-seconds=30"
})
class ProductionRunApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AIProjectRepository projectRepository;

    @Autowired
    private ProductionRunRepository productionRunRepository;

    @Autowired
    private DatasetRepository datasetRepository;

    @Autowired
    private DatasetAnalysisRepository datasetAnalysisRepository;

    @Autowired
    private DatasetPreparationRepository datasetPreparationRepository;

    @Autowired
    private DatasetVersionRepository datasetVersionRepository;

    @Autowired
    private BaseModelReferenceRepository baseModelRepository;

    @BeforeEach
    void cleanDatabase() {
        datasetPreparationRepository.deleteAll();
        datasetAnalysisRepository.deleteAll();
        productionRunRepository.deleteAll();
        baseModelRepository.deleteAll();
        for (var dataset : datasetRepository.findAll()) {
            datasetVersionRepository.findAllByDataset_IdOrderByVersionNumberDesc(dataset.getId())
                    .forEach(datasetVersionRepository::delete);
        }
        datasetRepository.deleteAll();
        projectRepository.deleteAll();
    }

    @Test
    void shouldCreateProjectWithSafeDefaults() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Assurance Prévoyance",
                                  "description": "Projet de spécialisation métier"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultTeacherDataPolicy").value("LOCAL_ONLY"))
                .andExpect(jsonPath("$.defaultDataClassification").value("INTERNAL"))
                .andReturn();

        JsonNode project = objectMapper.readTree(result.getResponse().getContentAsString());
        String projectId = project.get("id").asText();

        mockMvc.perform(get("/api/projects/{projectId}", projectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Assurance Prévoyance"));
    }




    @Test
    void shouldRejectPreparedDatasetAndKeepItUnavailableForProduction() throws Exception {
        String projectId = createProject();
        MvcResult createdDataset = mockMvc.perform(multipart(
                        "/api/projects/{projectId}/datasets",
                        projectId
                )
                        .file(csvFile("contacts.csv", "email\nalice@example.com\n"))
                        .param("name", "Contacts à examiner"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode dataset = objectMapper.readTree(createdDataset.getResponse().getContentAsString());
        String datasetId = dataset.get("id").asText();

        registerModel(projectId);

        MvcResult requested = mockMvc.perform(post(
                                "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/redactions",
                                projectId,
                                datasetId,
                                1
                        ))
                .andExpect(status().isAccepted())
                .andReturn();
        String preparationId = objectMapper.readTree(requested.getResponse().getContentAsString())
                .get("id")
                .asText();

        JsonNode completed = null;
        for (int attempt = 0; attempt < 100; attempt++) {
            MvcResult poll = mockMvc.perform(get(
                            "/api/projects/{projectId}/dataset-preparations/{preparationId}",
                            projectId,
                            preparationId
                    ))
                    .andExpect(status().isOk())
                    .andReturn();
            completed = objectMapper.readTree(poll.getResponse().getContentAsString());
            String state = completed.get("status").asText();
            if ("READY_FOR_REVIEW".equals(state) || "FAILED".equals(state) || "TIMED_OUT".equals(state)) {
                break;
            }
            Thread.sleep(100);
        }

        assertThat(completed).isNotNull();
        assertThat(completed.get("status").asText()).isEqualTo("READY_FOR_REVIEW");
        String outputVersionId = completed.get("outputDatasetVersionId").asText();

        mockMvc.perform(post(
                                "/api/projects/{projectId}/dataset-preparations/{preparationId}/reject",
                                projectId,
                                preparationId
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "comment": "Le résultat contient encore des informations à contrôler."
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Tentative avec version rejetée",
                                  "objective": "Ne doit pas être exécutée",
                                  "requestedStrategy": "FINE_TUNING",
                                  "datasetVersionId": "%s",
                                  "baseModelReference": "hf://org/base-model"
                                }
                                """.formatted(outputVersionId)))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldCreateRedactedDatasetVersionAndRequireHumanApprovalBeforeProduction() throws Exception {
        String projectId = createProject();
        MvcResult createdDataset = mockMvc.perform(multipart(
                        "/api/projects/{projectId}/datasets",
                        projectId
                )
                        .file(csvFile(
                                "customers.csv",
                                "email,phone,city\nalice@example.com,0612345678,Nantes\nbob@example.com,,Paris\n"
                        ))
                        .param("name", "Clients à préparer")
                        .param("dataClassification", "INTERNAL"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode dataset = objectMapper.readTree(createdDataset.getResponse().getContentAsString());
        String datasetId = dataset.get("id").asText();
        String sourceDatasetVersionId = dataset.get("latestVersion").get("id").asText();

        registerModel(projectId);

        MvcResult requested = mockMvc.perform(post(
                                "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/redactions",
                                projectId,
                                datasetId,
                                1
                        ))
                .andExpect(status().isAccepted())
                .andReturn();

        String preparationId = objectMapper.readTree(requested.getResponse().getContentAsString())
                .get("id")
                .asText();

        JsonNode completed = null;
        for (int attempt = 0; attempt < 100; attempt++) {
            MvcResult poll = mockMvc.perform(get(
                            "/api/projects/{projectId}/dataset-preparations/{preparationId}",
                            projectId,
                            preparationId
                    ))
                    .andExpect(status().isOk())
                    .andReturn();
            completed = objectMapper.readTree(poll.getResponse().getContentAsString());
            String state = completed.get("status").asText();
            if ("READY_FOR_REVIEW".equals(state) || "FAILED".equals(state) || "TIMED_OUT".equals(state)) {
                break;
            }
            Thread.sleep(100);
        }

        assertThat(completed).isNotNull();
        assertThat(completed.get("status").asText()).isEqualTo("READY_FOR_REVIEW");
        String outputVersionId = completed.get("outputDatasetVersionId").asText();

        mockMvc.perform(get(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}",
                        projectId,
                        datasetId,
                        2
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PREPARED"))
                .andExpect(jsonPath("$.reviewStatus").value("PENDING"))
                .andExpect(jsonPath("$.sourceVersionId").value(sourceDatasetVersionId))
                .andExpect(jsonPath("$.transformationType").value("REDACT_EMAIL_PHONE"));

        MvcResult outputDownload = mockMvc.perform(get(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/content",
                        projectId,
                        datasetId,
                        2
                ))
                .andExpect(status().isOk())
                .andReturn();
        String preparedContent = outputDownload.getResponse().getContentAsString();
        assertThat(preparedContent).contains("[EMAIL_REDACTED]");
        assertThat(preparedContent).contains("[PHONE_REDACTED]");
        assertThat(preparedContent).doesNotContain("alice@example.com");
        assertThat(preparedContent).doesNotContain("0612345678");

        MvcResult sourceDownload = mockMvc.perform(get(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/content",
                        projectId,
                        datasetId,
                        1
                ))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(sourceDownload.getResponse().getContentAsString()).contains("alice@example.com");
        assertThat(sourceDownload.getResponse().getContentAsString()).contains("0612345678");

        String productionRequest = """
                {
                  "name": "Fine-tuning avec version préparée",
                  "objective": "Utiliser le dataset après revue",
                  "requestedStrategy": "FINE_TUNING",
                  "datasetVersionId": "%s",
                  "baseModelReference": "hf://org/base-model"
                }
                """.formatted(outputVersionId);

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productionRequest))
                .andExpect(status().isConflict());

        mockMvc.perform(post(
                                "/api/projects/{projectId}/dataset-preparations/{preparationId}/approve",
                                projectId,
                                preparationId
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "comment": "Contrôle manuel effectué"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(get(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}",
                        projectId,
                        datasetId,
                        2
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("APPROVED"));

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productionRequest))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.datasetVersionId").value(outputVersionId));

        assertThat(datasetPreparationRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldProfileDatasetAsynchronouslyAndPersistPrivacySafeResult() throws Exception {
        String projectId = createProject();
        MvcResult created = mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(csvFile(
                                "customers.csv",
                                "email,phone,age\nalice@example.com,0612345678,32\nbob@example.com,,41\n"
                        ))
                        .param("name", "Clients à profiler"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode dataset = objectMapper.readTree(created.getResponse().getContentAsString());
        String datasetId = dataset.get("id").asText();
        int versionNumber = dataset.get("latestVersion").get("versionNumber").asInt();

        MvcResult queued = mockMvc.perform(post(
                                "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/profile",
                                projectId,
                                datasetId,
                                versionNumber
                        ))
                .andExpect(status().isAccepted())
                .andReturn();

        String analysisId = objectMapper.readTree(queued.getResponse().getContentAsString())
                .get("id")
                .asText();

        JsonNode completed = null;
        for (int attempt = 0; attempt < 100; attempt++) {
            MvcResult poll = mockMvc.perform(get(
                            "/api/projects/{projectId}/dataset-analyses/{analysisId}",
                            projectId,
                            analysisId
                    ))
                    .andExpect(status().isOk())
                    .andReturn();
            completed = objectMapper.readTree(poll.getResponse().getContentAsString());
            String status = completed.get("status").asText();
            if ("SUCCEEDED".equals(status) || "FAILED".equals(status) || "TIMED_OUT".equals(status)) {
                break;
            }
            Thread.sleep(100);
        }

        assertThat(completed).isNotNull();
        assertThat(completed.get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(completed.get("profile").get("details").get("recordCount").asInt()).isEqualTo(2);
        assertThat(completed.get("profile").get("piiDetection").get("emailOccurrences").asInt()).isEqualTo(2);
        assertThat(completed.get("profile").get("piiDetection").get("frenchPhoneOccurrences").asInt()).isEqualTo(1);

        String responseJson = completed.toString();
        assertThat(responseJson).doesNotContain("alice@example.com");
        assertThat(responseJson).doesNotContain("0612345678");
        assertThat(datasetAnalysisRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldUploadDatasetAndCreateImmutableVersionOne() throws Exception {
        String projectId = createProject();

        MvcResult result = mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(csvFile("faq.csv", "question,answer\nQ1,A1\n"))
                        .param("name", "Dataset de test"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Dataset de test"))
                .andExpect(jsonPath("$.latestVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.latestVersion.sha256").isNotEmpty())
                .andExpect(jsonPath("$.latestVersion.storageKey").doesNotExist())
                .andReturn();

        JsonNode dataset = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(dataset.get("latestVersion").get("fileSizeBytes").asLong()).isGreaterThan(0);
        assertThat(dataset.get("latestVersion").get("sha256").asText()).hasSize(64);
        assertThat(datasetRepository.count()).isEqualTo(1);
        assertThat(datasetVersionRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldCreateNewDatasetVersionWithoutOverwritingPreviousVersion() throws Exception {
        String projectId = createProject();
        String datasetId = createDatasetId(projectId, "INTERNAL");

        mockMvc.perform(multipart(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions",
                        projectId,
                        datasetId
                ).file(csvFile("faq-v2.csv", "question,answer\nQ2,A2\n")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versionNumber").value(2));

        mockMvc.perform(get(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions",
                        projectId,
                        datasetId
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].versionNumber").value(2))
                .andExpect(jsonPath("$[1].versionNumber").value(1));

        mockMvc.perform(get(
                        "/api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}",
                        projectId,
                        datasetId,
                        2
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.originalFileName").value("faq-v2.csv"));

        assertThat(datasetVersionRepository.count()).isEqualTo(2);
    }

    @Test
    void shouldRejectUnsupportedDatasetFileExtension() throws Exception {
        String projectId = createProject();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "payload.exe",
                MediaType.APPLICATION_OCTET_STREAM_VALUE,
                "not a dataset".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(file)
                        .param("name", "Fichier interdit"))
                .andExpect(status().isBadRequest());

        assertThat(datasetRepository.count()).isZero();
    }


    @Test
    void shouldRejectEmptyDatasetFile() throws Exception {
        String projectId = createProject();
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file",
                "empty.csv",
                "text/csv",
                new byte[0]
        );

        mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(emptyFile)
                        .param("name", "Fichier vide"))
                .andExpect(status().isBadRequest());

        assertThat(datasetRepository.count()).isZero();
    }

    @Test
    void shouldRejectDatasetClassificationLowerThanProjectDefault() throws Exception {
        String projectId = createProject("Projet confidentiel", "CONFIDENTIAL");

        mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(csvFile("faq.csv", "question,answer\nQ1,A1\n"))
                        .param("name", "Dataset sous-classé")
                        .param("dataClassification", "INTERNAL"))
                .andExpect(status().isBadRequest());

        assertThat(datasetRepository.count()).isZero();
    }

    @Test
    void shouldRegisterBaseModelAndExposeItsProvenance() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/models", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "Mistral Base",
                                  "modelReference": "hf://org/mistral-base",
                                  "sourceType": "HUGGING_FACE",
                                  "licenseIdentifier": "Apache-2.0"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andExpect(jsonPath("$.sourceType").value("HUGGING_FACE"))
                .andExpect(jsonPath("$.modelReference").value("hf://org/mistral-base"));

        mockMvc.perform(get("/api/projects/{projectId}/models", projectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].displayName").value("Mistral Base"));
    }

    @Test
    void shouldRejectModelReferenceWithWrongSourcePrefix() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/models", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "Mauvaise source",
                                  "modelReference": "ollama://llama3",
                                  "sourceType": "HUGGING_FACE"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectDuplicateModelReferenceWithinProject() throws Exception {
        String projectId = createProject();
        registerModel(projectId);

        mockMvc.perform(post("/api/projects/{projectId}/models", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "Modèle dupliqué",
                                  "modelReference": "hf://org/base-model",
                                  "sourceType": "HUGGING_FACE"
                                }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldCreateAndRetrieveFineTuningProductionRunUsingRegisteredResources() throws Exception {
        String projectId = createProject();
        String datasetVersionId = createDataset(projectId, "INTERNAL");
        String modelReference = registerModel(projectId);

        MvcResult result = mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Assistant prévoyance v1",
                                  "objective": "Adapter le modèle aux questions métier validées",
                                  "requestedStrategy": "FINE_TUNING",
                                  "datasetVersionId": "%s",
                                  "baseModelReference": "%s",
                                  "dataClassification": "INTERNAL"
                                }
                                """.formatted(datasetVersionId, modelReference)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.requestedStrategy").value("FINE_TUNING"))
                .andExpect(jsonPath("$.teacherDataPolicy").value("LOCAL_ONLY"))
                .andReturn();

        JsonNode run = objectMapper.readTree(result.getResponse().getContentAsString());
        String runId = run.get("id").asText();

        mockMvc.perform(get(
                        "/api/projects/{projectId}/production-runs/{runId}",
                        projectId,
                        runId
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.objective").value("Adapter le modèle aux questions métier validées"))
                .andExpect(jsonPath("$.baseModelReference").value(modelReference))
                .andExpect(jsonPath("$.datasetVersionId").value(datasetVersionId));

        assertThat(productionRunRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldAllowAutoStrategyToStartFromDatasetOnly() throws Exception {
        String projectId = createProject();
        String datasetVersionId = createDataset(projectId, "INTERNAL");

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Diagnostic documentaire",
                                  "objective": "Déterminer si un RAG suffit",
                                  "requestedStrategy": "AUTO",
                                  "datasetVersionId": "%s"
                                }
                                """.formatted(datasetVersionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestedStrategy").value("AUTO"))
                .andExpect(jsonPath("$.baseModelReference").value(nullValue()));
    }

    @Test
    void shouldAllowAutoStrategyToStartFromBaseModelOnly() throws Exception {
        String projectId = createProject();
        String modelReference = registerModel(projectId);

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Diagnostic modèle",
                                  "objective": "Évaluer le modèle avant de sélectionner un dataset",
                                  "requestedStrategy": "AUTO",
                                  "baseModelReference": "%s"
                                }
                                """.formatted(modelReference)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestedStrategy").value("AUTO"))
                .andExpect(jsonPath("$.baseModelReference").value(modelReference));
    }

    @Test
    void shouldRejectExplicitFineTuningWithoutDataset() throws Exception {
        String projectId = createProject();
        String modelReference = registerModel(projectId);

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Fine-tuning incomplet",
                                  "objective": "Adapter le comportement",
                                  "requestedStrategy": "FINE_TUNING",
                                  "baseModelReference": "%s"
                                }
                                """.formatted(modelReference)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectProductionWithoutAnySource() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Production vide",
                                  "objective": "Aucune ressource initiale",
                                  "requestedStrategy": "AUTO"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectRemoteTeacherForConfidentialDataset() throws Exception {
        String projectId = createProject();
        String datasetVersionId = createDataset(projectId, "CONFIDENTIAL");

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Dataset confidentiel",
                                  "objective": "Créer un assistant interne",
                                  "requestedStrategy": "AUTO",
                                  "datasetVersionId": "%s",
                                  "teacherDataPolicy": "APPROVED_REMOTE"
                                }
                                """.formatted(datasetVersionId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectProductionClassificationLowerThanDatasetClassification() throws Exception {
        String projectId = createProject();
        String datasetVersionId = createDataset(projectId, "CONFIDENTIAL");

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Tentative de déclassement",
                                  "objective": "Tester le contrôle de classification",
                                  "requestedStrategy": "AUTO",
                                  "datasetVersionId": "%s",
                                  "dataClassification": "PUBLIC",
                                  "teacherDataPolicy": "LOCAL_ONLY"
                                }
                                """.formatted(datasetVersionId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturnNotFoundWhenDatasetDoesNotBelongToProject() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Dataset absent",
                                  "objective": "Vérifier la référence dataset",
                                  "requestedStrategy": "AUTO",
                                  "datasetVersionId": "%s"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturnNotFoundWhenModelIsNotRegisteredInProject() throws Exception {
        String projectId = createProject();
        String datasetVersionId = createDataset(projectId, "INTERNAL");

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Modèle absent",
                                  "objective": "Vérifier la référence modèle",
                                  "requestedStrategy": "FINE_TUNING",
                                  "datasetVersionId": "%s",
                                  "baseModelReference": "hf://unknown/model"
                                }
                                """.formatted(datasetVersionId)))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturnNotFoundForUnknownProject() throws Exception {
        mockMvc.perform(post(
                                "/api/projects/{projectId}/production-runs",
                                UUID.randomUUID()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Assistant",
                                  "objective": "Créer un assistant",
                                  "datasetVersionId": "%s"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    private String createProject() throws Exception {
        return createProject("Projet de test", "INTERNAL");
    }

    private String createProject(String name, String classification) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "description": "Projet créé par le test d'intégration",
                                  "defaultDataClassification": "%s"
                                }
                                """.formatted(name, classification)))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
    }

    private String createDataset(String projectId, String classification) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(csvFile("faq.csv", "question,answer\nQ1,A1\n"))
                        .param("name", "Dataset de test")
                        .param("dataClassification", classification))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("latestVersion")
                .get("id")
                .asText();
    }

    private String createDatasetId(String projectId, String classification) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/projects/{projectId}/datasets", projectId)
                        .file(csvFile("faq.csv", "question,answer\nQ1,A1\n"))
                        .param("name", "Dataset de test")
                        .param("dataClassification", classification))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
    }

    private String registerModel(String projectId) throws Exception {
        mockMvc.perform(post("/api/projects/{projectId}/models", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "Modèle de base",
                                  "modelReference": "hf://org/base-model",
                                  "sourceType": "HUGGING_FACE",
                                  "licenseIdentifier": "Apache-2.0"
                                }
                                """))
                .andExpect(status().isCreated());

        return "hf://org/base-model";
    }

    private MockMultipartFile csvFile(String fileName, String content) {
        return new MockMultipartFile(
                "file",
                fileName,
                "text/csv",
                content.getBytes(StandardCharsets.UTF_8)
        );
    }
}
