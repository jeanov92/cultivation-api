package com.micultivo.cultivationapi.session.api;

import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.micultivo.cultivationapi.session.persistence.CultivationSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CultivationSessionIntegrationTest {
    private static final String SESSIONS = "/api/sessions";
    private static final String SESSION = """
            {"cultivation":"Learning","activity":"Reading","date":"2099-01-01",
             "durationInMinutes":20,"notes":"Chapter one"}
            """;

    private final MockMvc mvc;
    private final CultivationSessionRepository repository;

    @Autowired
    CultivationSessionIntegrationTest(MockMvc mvc, CultivationSessionRepository repository) {
        this.mvc = mvc;
        this.repository = repository;
    }

    @BeforeEach
    void clearSessions() {
        repository.deleteAllInBatch();
    }

    @Test
    void createsListsRetrievesPatchesAndDeletesASession() throws Exception {
        mvc.perform(get(SESSIONS)).andExpect(status().isOk()).andExpect(content().json("[]"));

        String location = create(SESSION);
        mvc.perform(get(SESSIONS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].activity").value("Reading"));
        mvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2099-01-01"));

        mvc.perform(patch(location).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"durationInMinutes":30,"notes":"   "}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationInMinutes").value(30))
                .andExpect(jsonPath("$.notes").value("Chapter one"));
        mvc.perform(patch(location).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"notes":"Chapter two"}
                                """))
                .andExpect(status().isOk());
        mvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationInMinutes").value(30))
                .andExpect(jsonPath("$.notes").value("Chapter two"));

        mvc.perform(delete(location)).andExpect(status().isNoContent()).andExpect(content().string(""));
        mvc.perform(get(location)).andExpect(status().isNotFound());
        mvc.perform(patch(location).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete(location)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsDuplicateCreatesAndPatchesWithoutChangingExistingData() throws Exception {
        create(SESSION);
        mvc.perform(post(SESSIONS).contentType(MediaType.APPLICATION_JSON).content(SESSION))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        String other = create(SESSION.replace("Reading", "Writing"));

        mvc.perform(patch(other).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activity":"Reading"}
                                """))
                .andExpect(status().isConflict());

        mvc.perform(get(other)).andExpect(jsonPath("$.activity").value("Writing"));
    }

    @Test
    void returnsConsistentBadRequestResponses() throws Exception {
        mvc.perform(post(SESSIONS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cultivation":"   ","durationInMinutes":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field",
                        hasItems("cultivation", "activity", "date", "durationInMinutes")));

        mvc.perform(post(SESSIONS).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        mvc.perform(post(SESSIONS).contentType(MediaType.APPLICATION_JSON).content(SESSION.replace("20", "2.5")))
                .andExpect(status().isBadRequest());
        mvc.perform(get(SESSIONS + "/abc")).andExpect(status().isBadRequest());

        mvc.perform(patch(create(SESSION)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activity":"  ","durationInMinutes":-1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItems("activity", "durationInMinutes")));
    }

    private String create(String body) throws Exception {
        return mvc.perform(post(SESSIONS).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith(SESSIONS + "/")))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
    }

    @Test
    void servesSwaggerUiAndDocumentsAllSessionOperations() throws Exception {
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(HttpHeaders.LOCATION, "/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Cultivation API"))
                .andExpect(jsonPath("$.paths['/api/sessions'].post.responses['201'].headers.Location").exists())
                .andExpect(jsonPath("$.paths['/api/sessions'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/sessions/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/sessions/{id}'].patch.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/sessions/{id}'].delete.responses['204']").exists());
    }
}
