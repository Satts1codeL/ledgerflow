package com.ledgerflow.workspace;

import com.ledgerflow.auth.RegisterRequest;
import com.ledgerflow.auth.UserRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkspaceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private WorkspaceMemberRepository workspaceMemberRepository;

    @Autowired
    private UserRepository userRepository;

    private final List<UUID> createdWorkspaceIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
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
    void createWorkspaceReturns201WithDefaultsAndAssignsCreatorAsAdmin() throws Exception {
        TestUser alice = registerUser("alice", "Alice Mercer");

        String payload = """
                {"name":"  Engineering Ops  "}
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/workspaces")
                        .header("Authorization", "Bearer " + alice.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Engineering Ops"))
                .andExpect(jsonPath("$.currencyCode").value("INR"))
                .andExpect(jsonPath("$.receiptRequiredThreshold").isString())
                .andExpect(jsonPath("$.receiptRequiredThreshold").value("500.00"))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID workspaceId = UUID.fromString(body.get("id").asString());
        createdWorkspaceIds.add(workspaceId);

        WorkspaceMemberEntity membership = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(workspaceId, alice.id())
                .orElseThrow();
        assertThat(membership.getRole()).isEqualTo(WorkspaceRole.ADMIN);

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId)
                        .header("Authorization", "Bearer " + alice.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptRequiredThreshold").isString())
                .andExpect(jsonPath("$.receiptRequiredThreshold").value("500.00"));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + alice.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId").value(alice.id().toString()))
                .andExpect(jsonPath("$[0].email").value(alice.email()))
                .andExpect(jsonPath("$[0].fullName").value("Alice Mercer"))
                .andExpect(jsonPath("$[0].role").value("ADMIN"));
    }

    @Test
    void userBelongingToMultipleWorkspacesSeesBothWithRespectiveRoles() throws Exception {
        TestUser alice = registerUser("alice-multi", "Alice Multi");
        TestUser bob = registerUser("bob-multi", "Bob Multi");

        UUID workspaceA = createWorkspace(alice.token(), "Workspace Alpha", "usd", new BigDecimal("250.5"));
        UUID workspaceB = createWorkspace(bob.token(), "Workspace Beta", "EUR", new BigDecimal("100.00"));

        addMember(bob.token(), workspaceB, alice.email(), WorkspaceRole.SUBMITTER);

        MvcResult listResult = mockMvc.perform(get("/api/v1/workspaces")
                        .header("Authorization", "Bearer " + alice.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn();

        JsonNode workspaces = objectMapper.readTree(listResult.getResponse().getContentAsString());
        Map<String, String> roleByWorkspaceId = Map.of(
                workspaces.get(0).get("id").asString(), workspaces.get(0).get("role").asString(),
                workspaces.get(1).get("id").asString(), workspaces.get(1).get("role").asString()
        );
        assertThat(roleByWorkspaceId)
                .containsEntry(workspaceA.toString(), "ADMIN")
                .containsEntry(workspaceB.toString(), "SUBMITTER");
    }

    @Test
    void nonMemberAttemptingGetWorkspaceOrMembersReceives403() throws Exception {
        TestUser owner = registerUser("owner", "Owner User");
        TestUser outsider = registerUser("outsider", "Outsider User");
        UUID workspaceId = createWorkspace(owner.token(), "Private Workspace", "INR", new BigDecimal("500.00"));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId)
                        .header("Authorization", "Bearer " + outsider.token()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + outsider.token()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void nonAdminAttemptingAddMemberOrUpdatePolicyReceives403() throws Exception {
        TestUser admin = registerUser("admin", "Admin User");
        TestUser submitter = registerUser("submitter", "Submitter User");
        TestUser manager = registerUser("manager", "Manager User");
        TestUser candidate = registerUser("candidate", "Candidate User");

        UUID workspaceId = createWorkspace(admin.token(), "Team Workspace", "INR", new BigDecimal("500.00"));
        addMember(admin.token(), workspaceId, submitter.email(), WorkspaceRole.SUBMITTER);
        addMember(admin.token(), workspaceId, manager.email(), WorkspaceRole.MANAGER);

        String addMemberPayload = objectMapper.writeValueAsString(
                new AddWorkspaceMemberRequest(candidate.email(), WorkspaceRole.SUBMITTER)
        );
        mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + submitter.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addMemberPayload))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        String policyPayload = """
                {"name":"Hijacked Name","receiptRequiredThreshold":0.00}
                """;
        mockMvc.perform(patch("/api/v1/workspaces/" + workspaceId + "/policy")
                        .header("Authorization", "Bearer " + manager.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(policyPayload))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void adminCanAddUpdateRoleRemoveMemberAndUpdatePolicy() throws Exception {
        TestUser admin = registerUser("admin-crud", "Admin Crud");
        TestUser member = registerUser("member-crud", "Member Crud");
        UUID workspaceId = createWorkspace(admin.token(), "Finance Ops", "INR", new BigDecimal("500.00"));

        mockMvc.perform(patch("/api/v1/workspaces/" + workspaceId + "/policy")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Finance Ops Global","receiptRequiredThreshold":1250.50}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Finance Ops Global"))
                .andExpect(jsonPath("$.receiptRequiredThreshold").value("1250.50"));

        String addPayload = objectMapper.writeValueAsString(
                new AddWorkspaceMemberRequest(member.email().toUpperCase(), WorkspaceRole.MANAGER)
        );
        mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(member.id().toString()))
                .andExpect(jsonPath("$.email").value(member.email()))
                .andExpect(jsonPath("$.fullName").value("Member Crud"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.joinedAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addPayload))
                .andExpect(status().isConflict());

        String updateRolePayload = objectMapper.writeValueAsString(new UpdateMemberRoleRequest(WorkspaceRole.FINANCE));
        mockMvc.perform(patch("/api/v1/workspaces/" + workspaceId + "/members/" + member.id())
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateRolePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(member.id().toString()))
                .andExpect(jsonPath("$.role").value("FINANCE"));

        mockMvc.perform(delete("/api/v1/workspaces/" + workspaceId + "/members/" + member.id())
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/members")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void demotingOrRemovingLastRemainingAdminReturns409Conflict() throws Exception {
        TestUser admin = registerUser("last-admin", "Last Admin");
        UUID workspaceId = createWorkspace(admin.token(), "Single Admin WS", "INR", new BigDecimal("500.00"));

        String demotePayload = objectMapper.writeValueAsString(new UpdateMemberRoleRequest(WorkspaceRole.FINANCE));
        mockMvc.perform(patch("/api/v1/workspaces/" + workspaceId + "/members/" + admin.id())
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(demotePayload))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("Cannot demote the last workspace admin"));

        mockMvc.perform(delete("/api/v1/workspaces/" + workspaceId + "/members/" + admin.id())
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("Cannot remove the last workspace admin"));
    }

    @Test
    void updatePolicyRejectsBlankWhitespaceNameWith400() throws Exception {
        TestUser admin = registerUser("blank-policy", "Blank Policy Admin");
        UUID workspaceId = createWorkspace(admin.token(), "Valid Name", "INR", new BigDecimal("500.00"));

        mockMvc.perform(patch("/api/v1/workspaces/" + workspaceId + "/policy")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.name").value("Workspace name must not be blank"));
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
