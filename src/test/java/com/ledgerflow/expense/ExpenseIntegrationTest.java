package com.ledgerflow.expense;

import com.ledgerflow.auth.RegisterRequest;
import com.ledgerflow.auth.UserRepository;
import com.ledgerflow.workspace.AddWorkspaceMemberRequest;
import com.ledgerflow.workspace.CreateWorkspaceRequest;
import com.ledgerflow.workspace.WorkspaceMemberEntity;
import com.ledgerflow.workspace.WorkspaceMemberRepository;
import com.ledgerflow.workspace.WorkspaceRepository;
import com.ledgerflow.workspace.WorkspaceRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExpenseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private WorkspaceMemberRepository workspaceMemberRepository;

    @Autowired
    private UserRepository userRepository;

    private final List<UUID> createdExpenseIds = new ArrayList<>();
    private final List<UUID> createdWorkspaceIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        if (!createdExpenseIds.isEmpty()) {
            expenseRepository.deleteAllById(createdExpenseIds);
            createdExpenseIds.clear();
        }
        for (UUID workspaceId : createdWorkspaceIds) {
            List<WorkspaceMemberEntity> members = workspaceMemberRepository.findAllByWorkspaceId(workspaceId);
            if (!members.isEmpty()) {
                workspaceMemberRepository.deleteAll(members);
            }
        }
        if (!createdWorkspaceIds.isEmpty()) {
            workspaceRepository.deleteAllById(createdWorkspaceIds);
            createdWorkspaceIds.clear();
        }
        if (!createdUserIds.isEmpty()) {
            userRepository.deleteAllById(createdUserIds);
            createdUserIds.clear();
        }
    }

    @Test
    void submitterCreatesDraftExpenseInheritingWorkspaceCurrencyAndFormattingAmount() throws Exception {
        TestUser admin = registerUser("admin-create", "Admin Create");
        TestUser submitter = registerUser("sub-create", "Submitter Create");
        UUID workspaceId = createWorkspace(admin.token(), "USD Workspace", "usd", new BigDecimal("500.00"));
        addMember(admin.token(), workspaceId, submitter.email(), WorkspaceRole.SUBMITTER);

        String payload = """
                {
                  "title": "  Flight to Bengaluru  ",
                  "merchant": "  IndiGo  ",
                  "category": " travel ",
                  "amount": 2400,
                  "expenseDate": "%s",
                  "description": "  Client onboarding trip  "
                }
                """.formatted(LocalDate.now().minusDays(1));

        MvcResult result = mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .header("Authorization", "Bearer " + submitter.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workspaceId").value(workspaceId.toString()))
                .andExpect(jsonPath("$.submitterId").value(submitter.id().toString()))
                .andExpect(jsonPath("$.title").value("Flight to Bengaluru"))
                .andExpect(jsonPath("$.merchant").value("IndiGo"))
                .andExpect(jsonPath("$.category").value("TRAVEL"))
                .andExpect(jsonPath("$.amount").isString())
                .andExpect(jsonPath("$.amount").value("2400.00"))
                .andExpect(jsonPath("$.currencyCode").value("USD"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID createdId = UUID.fromString(body.get("id").asString());
        createdExpenseIds.add(createdId);

        ExpenseEntity persisted = expenseRepository.findByIdAndWorkspaceId(createdId, workspaceId).orElseThrow();
        assertThat(persisted.getCategory()).isEqualTo("TRAVEL");

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .param("category", "travel")
                        .header("Authorization", "Bearer " + submitter.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(createdId.toString()))
                .andExpect(jsonPath("$.content[0].category").value("TRAVEL"));
    }

    @Test
    void invalidAmountOrFutureExpenseDateReturns400WithFieldErrors() throws Exception {
        TestUser admin = registerUser("admin-val", "Admin Validation");
        UUID workspaceId = createWorkspace(admin.token(), "Validation WS", "INR", new BigDecimal("500.00"));

        for (String badAmount : List.of("0.00", "-50.00", "12.345")) {
            String payload = """
                    {
                      "title": "Team Lunch",
                      "merchant": "Cafe",
                      "category": "MEALS",
                      "amount": %s,
                      "expenseDate": "%s"
                    }
                    """.formatted(badAmount, LocalDate.now());

            mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/expenses")
                            .header("Authorization", "Bearer " + admin.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.fieldErrors.amount").isNotEmpty());
        }

        String futureDatePayload = """
                {
                  "title": "Future Flight",
                  "merchant": "Airline",
                  "category": "TRAVEL",
                  "amount": 100.00,
                  "expenseDate": "%s"
                }
                """.formatted(LocalDate.now().plusDays(1));

        mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(futureDatePayload))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.expenseDate").isNotEmpty());
    }

    @Test
    void ownerCanEditAndDeleteOwnDraftExpense() throws Exception {
        TestUser submitter = registerUser("owner-edit", "Owner Edit");
        UUID workspaceId = createWorkspace(submitter.token(), "Edit WS", "INR", new BigDecimal("500.00"));
        UUID expenseId = createDraftExpense(submitter.token(), workspaceId, "Hotel Stay", "2400.00", "TRAVEL");

        String updatePayload = objectMapper.writeValueAsString(new UpdateExpenseRequest(
                "Hotel Stay Updated",
                "Taj Hotels",
                "LODGING",
                new BigDecimal("3150.50"),
                LocalDate.now().minusDays(2),
                "Updated receipt details"
        ));

        mockMvc.perform(put("/api/v1/workspaces/" + workspaceId + "/expenses/" + expenseId)
                        .header("Authorization", "Bearer " + submitter.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Hotel Stay Updated"))
                .andExpect(jsonPath("$.merchant").value("Taj Hotels"))
                .andExpect(jsonPath("$.category").value("LODGING"))
                .andExpect(jsonPath("$.amount").value("3150.50"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(delete("/api/v1/workspaces/" + workspaceId + "/expenses/" + expenseId)
                        .header("Authorization", "Bearer " + submitter.token()))
                .andExpect(status().isNoContent());
        createdExpenseIds.remove(expenseId);

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses/" + expenseId)
                        .header("Authorization", "Bearer " + submitter.token()))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonOwnerCannotViewEditDeleteOrListAnotherUsersDraftExpense() throws Exception {
        TestUser admin = registerUser("admin-draft", "Admin Draft");
        TestUser manager = registerUser("mgr-draft", "Manager Draft");
        TestUser submitter = registerUser("sub-draft", "Submitter Draft");

        UUID workspaceId = createWorkspace(admin.token(), "Draft Isolation WS", "INR", new BigDecimal("500.00"));
        addMember(admin.token(), workspaceId, manager.email(), WorkspaceRole.MANAGER);
        addMember(admin.token(), workspaceId, submitter.email(), WorkspaceRole.SUBMITTER);

        UUID draftId = createDraftExpense(submitter.token(), workspaceId, "Private Draft", "450.00", "SUPPLIES");

        String editPayload = objectMapper.writeValueAsString(new UpdateExpenseRequest(
                "Tampered",
                "Merchant",
                "SUPPLIES",
                new BigDecimal("450.00"),
                LocalDate.now(),
                null
        ));

        for (TestUser nonOwner : List.of(admin, manager)) {
            mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses/" + draftId)
                            .header("Authorization", "Bearer " + nonOwner.token()))
                    .andExpect(status().isForbidden());

            mockMvc.perform(put("/api/v1/workspaces/" + workspaceId + "/expenses/" + draftId)
                            .header("Authorization", "Bearer " + nonOwner.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(editPayload))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete("/api/v1/workspaces/" + workspaceId + "/expenses/" + draftId)
                            .header("Authorization", "Bearer " + nonOwner.token()))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses")
                            .header("Authorization", "Bearer " + nonOwner.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0))
                    .andExpect(jsonPath("$.content.length()").value(0));
        }
    }

    @Test
    void crossWorkspaceAccessToExpenseReturns403() throws Exception {
        TestUser userA = registerUser("user-a", "User A");
        TestUser userB = registerUser("user-b", "User B");

        UUID workspaceA = createWorkspace(userA.token(), "Workspace A", "INR", new BigDecimal("500.00"));
        createWorkspace(userB.token(), "Workspace B", "INR", new BigDecimal("500.00"));

        UUID expenseA = createDraftExpense(userA.token(), workspaceA, "Workspace A Expense", "900.00", "TRAVEL");

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceA + "/expenses/" + expenseA)
                        .header("Authorization", "Bearer " + userB.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceA + "/expenses")
                        .header("Authorization", "Bearer " + userB.token()))
                .andExpect(status().isForbidden());
    }

    @Test
    void pendingManagerExpenseBlocksEditAndDeleteWith409WhileManagerCanViewAndList() throws Exception {
        TestUser admin = registerUser("admin-non-draft", "Admin NonDraft");
        TestUser manager = registerUser("mgr-non-draft", "Manager NonDraft");
        TestUser submitter = registerUser("sub-non-draft", "Submitter NonDraft");
        TestUser otherSubmitter = registerUser("sub2-non-draft", "Other Submitter");

        UUID workspaceId = createWorkspace(admin.token(), "Workflow Visibility WS", "INR", new BigDecimal("500.00"));
        addMember(admin.token(), workspaceId, manager.email(), WorkspaceRole.MANAGER);
        addMember(admin.token(), workspaceId, submitter.email(), WorkspaceRole.SUBMITTER);
        addMember(admin.token(), workspaceId, otherSubmitter.email(), WorkspaceRole.SUBMITTER);

        ExpenseEntity seeded = new ExpenseEntity(
                workspaceId,
                submitter.id(),
                "Submitted Cloud Bill",
                "AWS",
                "INFRA",
                new BigDecimal("1999.00"),
                "INR",
                LocalDate.now().minusDays(1),
                "Monthly cloud invoice"
        );
        seeded.assignStatus(ExpenseStatus.PENDING_MANAGER);
        ExpenseEntity saved = expenseRepository.saveAndFlush(seeded);
        createdExpenseIds.add(saved.getId());

        String updatePayload = objectMapper.writeValueAsString(new UpdateExpenseRequest(
                "Changed Title",
                "AWS",
                "INFRA",
                new BigDecimal("1999.00"),
                LocalDate.now().minusDays(1),
                null
        ));

        mockMvc.perform(put("/api/v1/workspaces/" + workspaceId + "/expenses/" + saved.getId())
                        .header("Authorization", "Bearer " + submitter.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(delete("/api/v1/workspaces/" + workspaceId + "/expenses/" + saved.getId())
                        .header("Authorization", "Bearer " + submitter.token()))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses/" + saved.getId())
                        .header("Authorization", "Bearer " + manager.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(saved.getId().toString()))
                .andExpect(jsonPath("$.status").value("PENDING_MANAGER"))
                .andExpect(jsonPath("$.amount").value("1999.00"));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .param("status", "PENDING_MANAGER")
                        .param("category", "infra")
                        .header("Authorization", "Bearer " + manager.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(saved.getId().toString()));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses/" + saved.getId())
                        .header("Authorization", "Bearer " + otherSubmitter.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .param("submitterId", submitter.id().toString())
                        .header("Authorization", "Bearer " + otherSubmitter.token()))
                .andExpect(status().isForbidden());

        assertThat(expenseRepository.findByIdAndWorkspaceId(saved.getId(), workspaceId)).isPresent();
    }

    @Test
    void unsupportedSortFieldAndInvalidStatusQueryParamReturn400ProblemDetail() throws Exception {
        TestUser admin = registerUser("admin-bad-query", "Admin BadQuery");
        UUID workspaceId = createWorkspace(admin.token(), "Bad Query WS", "INR", new BigDecimal("500.00"));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .param("sort", "invalidField,asc")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.detail").value("Unsupported sort field: invalidField"));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .param("status", "INVALID")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Invalid Parameter"));
    }

    private UUID createDraftExpense(
            String token,
            UUID workspaceId,
            String title,
            String amount,
            String category
    ) throws Exception {
        String payload = objectMapper.writeValueAsString(new CreateExpenseRequest(
                title,
                "Test Merchant",
                category,
                new BigDecimal(amount),
                LocalDate.now(),
                "Test expense"
        ));
        MvcResult result = mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID expenseId = UUID.fromString(body.get("id").asString());
        createdExpenseIds.add(expenseId);
        return expenseId;
    }

    private TestUser registerUser(String prefix, String fullName) throws Exception {
        String email = prefix + "-" + UUID.randomUUID() + "@test.com";
        String payload = objectMapper.writeValueAsString(new RegisterRequest(email, "StrongPassword123!", fullName));
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID userId = UUID.fromString(body.get("user").get("id").asString());
        createdUserIds.add(userId);
        return new TestUser(userId, email, body.get("accessToken").asString());
    }

    private UUID createWorkspace(
            String token,
            String name,
            String currencyCode,
            BigDecimal threshold
    ) throws Exception {
        String payload = objectMapper.writeValueAsString(new CreateWorkspaceRequest(name, currencyCode, threshold));
        MvcResult result = mockMvc.perform(post("/api/v1/workspaces")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID workspaceId = UUID.fromString(body.get("id").asString());
        createdWorkspaceIds.add(workspaceId);
        return workspaceId;
    }

    private void addMember(String adminToken, UUID workspaceId, String email, WorkspaceRole role) throws Exception {
        String payload = objectMapper.writeValueAsString(new AddWorkspaceMemberRequest(email, role));
        mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated());
    }

    private record TestUser(UUID id, String email, String token) {
    }
}
