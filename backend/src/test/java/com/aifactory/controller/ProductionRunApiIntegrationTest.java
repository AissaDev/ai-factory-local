package com.aifactory.controller;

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
import org.springframework.test.context.TestPropertySource;
import org.hamcrest.Matchers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
        "spring.h2.console.enabled=false"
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

    @BeforeEach
    void cleanDatabase() {
        productionRunRepository.deleteAll();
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
    void shouldCreateAndRetrieveFineTuningProductionRun() throws Exception {
        String projectId = createProject();

        MvcResult result = mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Assistant prévoyance v1",
                                  "objective": "Adapter le modèle aux questions métier validées",
                                  "requestedStrategy": "FINE_TUNING",
                                  "datasetVersionId": "%s",
                                  "baseModelReference": "hf://org/base-model",
                                  "dataClassification": "INTERNAL"
                                }
                                """.formatted(UUID.randomUUID())))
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
                .andExpect(jsonPath("$.baseModelReference").value("hf://org/base-model"));

        assertThat(productionRunRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldAllowAutoStrategyToStartFromDatasetOnly() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Diagnostic documentaire",
                                  "objective": "Déterminer si un RAG suffit",
                                  "requestedStrategy": "AUTO",
                                  "datasetVersionId": "%s"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestedStrategy").value("AUTO"))
                .andExpect(jsonPath("$.baseModelReference").value(Matchers.nullValue()));
    }


    @Test
    void shouldAllowAutoStrategyToStartFromBaseModelOnly() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Diagnostic modèle",
                                  "objective": "Évaluer le modèle avant de sélectionner un dataset",
                                  "requestedStrategy": "AUTO",
                                  "baseModelReference": "hf://org/base-model"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestedStrategy").value("AUTO"))
                .andExpect(jsonPath("$.baseModelReference").value("hf://org/base-model"));
    }

    @Test
    void shouldRejectExplicitFineTuningWithoutDatasetOrBaseModel() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Fine-tuning incomplet",
                                  "objective": "Adapter le comportement",
                                  "requestedStrategy": "FINE_TUNING",
                                  "baseModelReference": "hf://org/base-model"
                                }
                                """))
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
    void shouldRejectRemoteTeacherForConfidentialData() throws Exception {
        String projectId = createProject();

        mockMvc.perform(post("/api/projects/{projectId}/production-runs", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Dataset confidentiel",
                                  "objective": "Créer un assistant interne",
                                  "requestedStrategy": "AUTO",
                                  "datasetVersionId": "%s",
                                  "dataClassification": "CONFIDENTIAL",
                                  "teacherDataPolicy": "APPROVED_REMOTE"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
    }


    @Test
    void shouldRejectLowerDataClassificationThanProjectDefault() throws Exception {
        MvcResult projectResult = mockMvc.perform(post("/api/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Projet confidentiel",
                                  "defaultTeacherDataPolicy": "LOCAL_ONLY",
                                  "defaultDataClassification": "CONFIDENTIAL"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projectResult.getResponse().getContentAsString())
                .get("id")
                .asText();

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
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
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
        MvcResult result = mockMvc.perform(post("/api/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Projet de test",
                                  "description": "Projet créé par le test d'intégration"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
    }
}
