package com.fitcore.membership;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties="fitcore.membership.local-activation-enabled=false")
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@ActiveProfiles("demo")
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class LocalAcquisitionDisabledTest {
    static final String PASSWORD=UUID.randomUUID().toString();
    static final Path DIRECTORY=temporary();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    static Path temporary() {
        try{return Files.createTempDirectory("fitcore-no-local-activation-");}
        catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
    }
    @DynamicPropertySource static void settings(DynamicPropertyRegistry p) {
        p.add("fitcore.database.path",()->DIRECTORY.resolve("fitcore-demo.db").toString());
        p.add("fitcore.demo.password",()->PASSWORD); p.add("fitcore.demo.days",()->"1");
        p.add("fitcore.security.bcrypt-strength",()->"10"); p.add("logging.level.root",()->"ERROR");
    }
    @Test void everyFreeLifecycleEndpointAndCompatibilityAliasFailsClosed() throws Exception {
        var initial=mvc.perform(get("/api/auth/csrf")).andReturn();
        var session=(MockHttpSession)initial.getRequest().getSession();
        var token=json.readTree(initial.getResponse().getContentAsString());
        mvc.perform(post("/api/auth/login").session(session).header(token.get("headerName").asText(),token.get("token").asText())
            .contentType("application/json").content(json.writeValueAsString(Map.of("email","member.active@example.test","password",PASSWORD))))
            .andExpect(status().isOk());
        token=json.readTree(mvc.perform(get("/api/auth/csrf").session(session)).andReturn().getResponse().getContentAsString());
        for(String route:List.of("activeaza","local/acquire","local/replace","local/renew","local/end")) {
            var payload=route.equals("local/replace") ? Map.of("membershipId",1,"tipId",2)
                    : route.equals("activeaza") || route.equals("local/acquire") ? Map.of("tipId",2) : Map.of("membershipId",1);
            var response=mvc.perform(post("/api/abonamente/"+route).session(session).header(token.get("headerName").asText(),token.get("token").asText())
                .contentType("application/json").content(json.writeValueAsString(payload))).andExpect(status().isConflict()).andReturn();
            assertEquals("LOCAL_SIMULATION_DISABLED",json.readTree(response.getResponse().getContentAsString()).get("error").asText());
        }
        var eligibility=mvc.perform(get("/api/abonamente/client/3/eligibilitate").session(session)).andExpect(status().isOk()).andReturn();
        assertFalse(json.readTree(eligibility.getResponse().getContentAsString()).get("localSimulationEnabled").asBoolean());
    }
}
