package com.carecircle.common;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every kind of error comes back in the same JSON shape: {"status", "title", "detail", ...}. */
class ErrorResponsesIT extends AbstractIntegrationTest {

    @Test
    void notLoggedInIsJson401() throws Exception {
        perform(get("/api/me"), null)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Please log in to continue."));
    }

    @Test
    void aBadOrExpiredTokenIsJson401() throws Exception {
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Please log in to continue."));
    }

    @Test
    void anUnknownUrlIsJson404() throws Exception {
        perform(get("/api/does-not-exist"), registerUser("Sara"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void theWrongMethodIsJson405() throws Exception {
        perform(delete("/api/me"), registerUser("Sara"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void malformedJsonIsJson400() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void swaggerDescribesTheApi() throws Exception {
        perform(get("/v3/api-docs"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("CareCircle API"))
                .andExpect(jsonPath("$.paths['/api/doses/{doseId}/administer']").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"));
        perform(get("/swagger-ui/index.html"), null)
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(containsString("Swagger UI")));
    }

    @Test
    void theDemoIsOffUnlessEnabled() throws Exception {
        perform(get("/api/demo"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.password").doesNotExist());
    }
}
