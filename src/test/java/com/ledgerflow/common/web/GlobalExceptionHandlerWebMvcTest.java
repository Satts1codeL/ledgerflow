package com.ledgerflow.common.web;

import com.ledgerflow.auth.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = TestErrorController.class,
        properties = "app.jwt.secret=test-jwt-secret-key-at-least-32-bytes-long"
)
@Import(SecurityConfig.class)
@WithMockUser(username = "tester")
class GlobalExceptionHandlerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void echoesValidRequestIdHeader() throws Exception {
        String validId = "req-123.abc_45";

        mockMvc.perform(get("/test/ok").header(RequestCorrelationFilter.HEADER_NAME, validId))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestCorrelationFilter.HEADER_NAME, validId));
    }

    @Test
    void generatesUuidWhenRequestIdMissingOrInvalid() throws Exception {
        MvcResult missingResult = mockMvc.perform(get("/test/ok"))
                .andExpect(status().isOk())
                .andReturn();
        String missingHeader = missingResult.getResponse().getHeader(RequestCorrelationFilter.HEADER_NAME);
        assertThat(missingHeader).isNotBlank();
        assertThat(UUID.fromString(missingHeader)).isNotNull();

        MvcResult newlineResult = mockMvc.perform(get("/test/ok")
                        .header(RequestCorrelationFilter.HEADER_NAME, "bad\nid"))
                .andExpect(status().isOk())
                .andReturn();
        String newlineHeader = newlineResult.getResponse().getHeader(RequestCorrelationFilter.HEADER_NAME);
        assertThat(newlineHeader).isNotEqualTo("bad\nid");
        assertThat(UUID.fromString(newlineHeader)).isNotNull();

        String tooLong = "a".repeat(65);
        MvcResult tooLongResult = mockMvc.perform(get("/test/ok")
                        .header(RequestCorrelationFilter.HEADER_NAME, tooLong))
                .andExpect(status().isOk())
                .andReturn();
        String tooLongHeader = tooLongResult.getResponse().getHeader(RequestCorrelationFilter.HEADER_NAME);
        assertThat(tooLongHeader).isNotEqualTo(tooLong);
        assertThat(UUID.fromString(tooLongHeader)).isNotNull();
    }

    @Test
    void validationFailureReturnsProblemDetailWithFieldErrors() throws Exception {
        String requestId = "val-req-01";

        MvcResult result = mockMvc.perform(post("/test/validate")
                        .header(RequestCorrelationFilter.HEADER_NAME, requestId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"amount\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(RequestCorrelationFilter.HEADER_NAME, requestId))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.fieldErrors.title").value("title must not be blank"))
                .andExpect(jsonPath("$.fieldErrors.amount").value("amount must be positive"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("\"timestamp\"");
    }

    @Test
    void resourceNotFoundReturns404ProblemDetail() throws Exception {
        assertProblemResponse("/test/not-found", 404, "Resource Not Found", "Expense 123 not found");
    }

    @Test
    void forbiddenOperationReturns403ProblemDetail() throws Exception {
        assertProblemResponse("/test/forbidden", 403, "Forbidden", "Cannot approve own expense");
    }

    @Test
    void conflictExceptionReturns409ProblemDetail() throws Exception {
        assertProblemResponse("/test/conflict", 409, "Conflict", "Expense is already approved");
    }

    @Test
    void optimisticLockingFailureReturns409GenericMessage() throws Exception {
        String requestId = "opt-lock-01";

        mockMvc.perform(get("/test/optimistic-lock")
                        .header(RequestCorrelationFilter.HEADER_NAME, requestId))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Concurrent Modification"))
                .andExpect(jsonPath("$.detail").value("The resource was modified by another request. Please reload and retry."))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(content().string(not(containsString("Row version mismatch"))));
    }

    @Test
    void businessRuleViolationReturns422ProblemDetail() throws Exception {
        assertProblemResponse(
                "/test/business-rule",
                422,
                "Business Rule Violation",
                "Receipt is required for expenses at or above 500.00"
        );
    }

    @Test
    void unhandledExceptionReturns500WithoutLeakingMessage() throws Exception {
        String requestId = "err-500-01";

        mockMvc.perform(get("/test/unexpected")
                        .header(RequestCorrelationFilter.HEADER_NAME, requestId))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.detail").value("An unexpected internal error occurred."))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(content().string(not(containsString("Sensitive internal DB connection detail"))));
    }

    private void assertProblemResponse(String path, int expectedStatus, String expectedTitle, String expectedDetail)
            throws Exception {
        String requestId = "req-" + expectedStatus;

        MvcResult result = mockMvc.perform(get(path)
                        .header(RequestCorrelationFilter.HEADER_NAME, requestId))
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(RequestCorrelationFilter.HEADER_NAME, requestId))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.title").value(expectedTitle))
                .andExpect(jsonPath("$.detail").value(expectedDetail))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.timestamp").isString())
                .andReturn();

        // Ensure timestamp parses cleanly as a UTC Instant
        String body = result.getResponse().getContentAsString();
        String marker = "\"timestamp\":\"";
        int start = body.indexOf(marker) + marker.length();
        int end = body.indexOf('"', start);
        assertThat(Instant.parse(body.substring(start, end))).isNotNull();
    }
}
