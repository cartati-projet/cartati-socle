package com.bankati.user.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Parcours complet dans le service :
 * connexion de l'administrateur initial, changement de mot de passe obligatoire,
 * création d'un agent, puis création d'un client par cet agent.
 * L'identité est portée par le JWT renvoyé à la connexion (en-tête Authorization: Bearer).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
// Base H2 neuve pour chaque test : full_onboarding_flow change le mot de passe de l'administrateur initial
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AuthFlowIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String ADMIN_PHONE = "0600000000";
    private static final String ADMIN_INITIAL_PASSWORD = "Admin-Initial-2026";
    private static final String ADMIN_NEW_PASSWORD = "Admin-Nouveau-2026";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void full_onboarding_flow() throws Exception {
        // 1. Première connexion : un jeton est émis, mais seul le changement de mot de passe est autorisé
        JsonNode firstLogin = login(ADMIN_PHONE, ADMIN_INITIAL_PASSWORD);
        assertThat(firstLogin.get("passwordChangeRequired").asBoolean()).isTrue();
        assertThat(firstLogin.get("token").asText()).isNotBlank();
        String adminToken = firstLogin.get("token").asText();

        mvc.perform(get("/api/users/me").header(AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

        // 2. Changement de mot de passe
        changePassword(adminToken, ADMIN_INITIAL_PASSWORD, ADMIN_NEW_PASSWORD);

        // 3. L'administrateur a maintenant accès à son profil
        JsonNode secondLogin = login(ADMIN_PHONE, ADMIN_NEW_PASSWORD);
        assertThat(secondLogin.get("passwordChangeRequired").asBoolean()).isFalse();
        adminToken = secondLogin.get("token").asText();
        mvc.perform(get("/api/users/me").header(AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        // 4. L'administrateur crée un agent
        JsonNode agent = createUser(adminToken, "0612345678", "AGENT", "AA111111");
        String agentPhone = agent.get("user").get("phoneNumber").asText();
        String agentTempPassword = agent.get("temporaryPassword").asText();

        // 5. L'agent se connecte, change son mot de passe, puis crée un client
        String agentFirstToken = login(agentPhone, agentTempPassword).get("token").asText();
        changePassword(agentFirstToken, agentTempPassword, "Agent-Nouveau-2026");
        String agentToken = login(agentPhone, "Agent-Nouveau-2026").get("token").asText();

        createUser(agentToken, "0698765432", "CLIENT", "BB222222");

        // 6. Un agent ne peut pas lister tous les utilisateurs
        mvc.perform(get("/api/users").header(AUTHORIZATION, bearer(agentToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_OPERATION"));
    }

    @Test
    void wrong_password_is_rejected_with_a_stable_error_code() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "0600000000", "password": "mauvais"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void account_is_blocked_after_five_failed_logins_even_with_the_right_password() throws Exception {
        // Utilisateur dédié : les autres tests utilisent l'administrateur initial
        String adminToken = activeAdminToken();
        JsonNode client = createUser(adminToken, "0699000001", "CLIENT", "ZZ000001");
        String phone = client.get("user").get("phoneNumber").asText();
        String password = client.get("temporaryPassword").asText();

        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"phoneNumber": "%s", "password": "mauvais"}
                                    """.formatted(phone)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }

        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "%s", "password": "%s"}
                                """.formatted(phone, password)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_BLOCKED"));
    }

    @Test
    void agent_cannot_create_an_agent_through_the_api() throws Exception {
        String adminToken = activeAdminToken();
        JsonNode agent = createUser(adminToken, "0699000002", "AGENT", "ZZ000002");
        String phone = agent.get("user").get("phoneNumber").asText();
        String tempPassword = agent.get("temporaryPassword").asText();
        changePassword(login(phone, tempPassword).get("token").asText(), tempPassword, "Agent-Nouveau-2026");
        String agentToken = login(phone, "Agent-Nouveau-2026").get("token").asText();

        mvc.perform(post("/api/users")
                        .header(AUTHORIZATION, bearer(agentToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "0699000003", "firstName": "Test", "lastName": "CardFlow",
                                 "nationalId": "ZZ000003", "role": "AGENT"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_OPERATION"));
    }

    @Test
    void request_without_token_is_rejected() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void forged_x_user_id_header_no_longer_identifies_anyone() throws Exception {
        // L'ancien mécanisme (en-tête X-User-Id) est supprimé : il ne donne plus aucun accès
        String adminId = login(ADMIN_PHONE, ADMIN_INITIAL_PASSWORD).get("userId").asText();

        mvc.perform(get("/api/users/me").header("X-User-Id", adminId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void tampered_token_is_rejected() throws Exception {
        String token = activeAdminToken();
        // On modifie la signature (dernier segment) : le jeton n'est plus valide
        String tampered = token.substring(0, token.length() - 4) + (token.endsWith("AAAA") ? "BBBB" : "AAAA");

        mvc.perform(get("/api/users/me").header(AUTHORIZATION, bearer(tampered)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void garbage_token_is_rejected() throws Exception {
        mvc.perform(get("/api/users/me").header(AUTHORIZATION, "Bearer pas.un.jeton"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    /** Première connexion de l'administrateur initial et changement du mot de passe : renvoie un jeton exploitable. */
    private String activeAdminToken() throws Exception {
        String firstToken = login(ADMIN_PHONE, ADMIN_INITIAL_PASSWORD).get("token").asText();
        changePassword(firstToken, ADMIN_INITIAL_PASSWORD, ADMIN_NEW_PASSWORD);
        return login(ADMIN_PHONE, ADMIN_NEW_PASSWORD).get("token").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private JsonNode login(String phone, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "%s", "password": "%s"}
                                """.formatted(phone, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private void changePassword(String token, String current, String next) throws Exception {
        mvc.perform(post("/api/auth/change-password")
                        .header(AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword": "%s", "newPassword": "%s"}
                                """.formatted(current, next)))
                .andExpect(status().isNoContent());
    }

    private JsonNode createUser(String callerToken, String phone, String role, String nationalId) throws Exception {
        MvcResult result = mvc.perform(post("/api/users")
                        .header(AUTHORIZATION, bearer(callerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "%s", "firstName": "Test", "lastName": "CardFlow",
                                 "nationalId": "%s", "role": "%s"}
                                """.formatted(phone, nationalId, role)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
