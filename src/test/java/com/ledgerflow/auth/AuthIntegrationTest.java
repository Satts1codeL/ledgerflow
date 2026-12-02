package com.ledgerflow.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanupCreatedUsers() {
        if (!createdUserIds.isEmpty()) {
            userRepository.deleteAllById(createdUserIds);
            createdUserIds.clear();
        }
    }

    @Test
    void registerPersistsBcryptHashAndIssuesBearerJwt() throws Exception {
        String email = uniqueEmail("alice");
        String rawPassword = "StrongPassword123!";

        JsonNode body = registerUser(email, rawPassword, "Alice Mercer");

        assertThat(body.get("tokenType").asString()).isEqualTo("Bearer");
        assertThat(body.get("expiresIn").asLong()).isEqualTo(3600L);
        assertThat(body.get("accessToken").asString()).isNotBlank();

        UUID userId = UUID.fromString(body.get("user").get("id").asString());
        UserEntity persisted = userRepository.findById(userId).orElseThrow();
        assertThat(persisted.getEmail()).isEqualTo(email);
        assertThat(persisted.getFullName()).isEqualTo("Alice Mercer");
        assertThat(persisted.getPasswordHash()).isNotEqualTo(rawPassword);
        assertThat(persisted.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches(rawPassword, persisted.getPasswordHash())).isTrue();
    }

    @Test
    void duplicateEmailRegistrationIncludingCaseDifferenceReturns409ProblemDetail() throws Exception {
        String baseEmail = uniqueEmail("CaseSensitiveUser");
        registerUser(baseEmail.toLowerCase(), "StrongPassword123!", "First User");

        String mixedCasePayload = objectMapper.writeValueAsString(
                new RegisterRequest(baseEmail.toUpperCase(), "AnotherPass123!", "Second User")
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mixedCasePayload))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @Test
    void loginWithValidCredentialsReturns200AndJwt() throws Exception {
        String email = uniqueEmail("bob");
        String rawPassword = "ValidLoginPass123!";
        registerUser(email, rawPassword, "Bob Vance");

        String loginPayload = """
                {"email":"  %s ","password":"%s"}
                """.formatted(email.toUpperCase(), rawPassword);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.fullName").value("Bob Vance"));
    }

    @Test
    void loginWithWrongPasswordOrUnknownEmailReturnsIdentical401Detail() throws Exception {
        String existingEmail = uniqueEmail("carol");
        registerUser(existingEmail, "CorrectPass123!", "Carol Danvers");

        String wrongPasswordPayload = objectMapper.writeValueAsString(
                new LoginRequest(existingEmail, "WrongPass123!")
        );
        MvcResult wrongPasswordResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongPasswordPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andReturn();

        String unknownEmailPayload = objectMapper.writeValueAsString(
                new LoginRequest(uniqueEmail("unknown"), "AnyPass123!")
        );
        MvcResult unknownEmailResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unknownEmailPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andReturn();

        JsonNode wrongPwJson = objectMapper.readTree(wrongPasswordResult.getResponse().getContentAsString());
        JsonNode unknownJson = objectMapper.readTree(unknownEmailResult.getResponse().getContentAsString());
        assertThat(wrongPwJson.get("detail").asString())
                .isEqualTo("Invalid email or password")
                .isEqualTo(unknownJson.get("detail").asString());
    }

    @Test
    void meEndpointValidatesBearerJwtAndRejectsMissingOrTamperedTokens() throws Exception {
        String email = uniqueEmail("dave");
        JsonNode authBody = registerUser(email, "StrongPassword123!", "Dave Lister");
        String token = authBody.get("accessToken").asString();
        String expectedId = authBody.get("user").get("id").asString();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(expectedId))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.fullName").value("Dave Lister"));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        String tamperedToken = tamperSignature(token);
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + tamperedToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticatedWorkspaceRequestReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/workspaces/00000000-0000-0000-0000-000000000001"))
                .andExpect(status().isUnauthorized());
    }

    private JsonNode registerUser(String email, String password, String fullName) throws Exception {
        String payload = objectMapper.writeValueAsString(new RegisterRequest(email, password, fullName));
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        createdUserIds.add(UUID.fromString(body.get("user").get("id").asString()));
        return body;
    }

    private String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@test.com";
    }

    private String tamperSignature(String jwt) {
        int lastDot = jwt.lastIndexOf('.');
        String signature = jwt.substring(lastDot + 1);
        char replacement = signature.charAt(0) == 'a' ? 'b' : 'a';
        return jwt.substring(0, lastDot + 1) + replacement + signature.substring(1);
    }
}
