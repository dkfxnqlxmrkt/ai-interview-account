package com.aiinterview.account.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aiinterview.account.auth.application.OAuth2AuthorizationCodeService;
import com.aiinterview.account.support.Contracts;
import com.aiinterview.account.support.IntegrationTest;
import com.aiinterview.account.support.RefreshCookies;
import com.aiinterview.account.support.TestUsers;
import com.aiinterview.account.user.domain.UserRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** frontend가 호출하는 계정 REST 응답(인증·사용자·공통 오류)이 backend의 레포 간 계약 {@code rest/**}에 맞는지 확인한다. */
@IntegrationTest
class RestContractIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    OAuth2AuthorizationCodeService authorizationCodeService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TransactionTemplate transactionTemplate;

    String loginId;
    long userId;
    String authorization;
    String refreshToken;

    @BeforeEach
    void setUp() throws Exception {
        loginId = "contract_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        TestUsers.markEmailVerified(jdbcTemplate, loginId + "@example.com");
        JsonNode signup = perform(
                post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "loginId",
                                loginId,
                                "password",
                                PASSWORD,
                                "name",
                                "계약",
                                "email",
                                loginId + "@example.com"))),
                status().isCreated(),
                Contracts.REST_SIGNUP);
        userId = signup.get("userId").asLong();
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("loginId", loginId, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        String body = login.getResponse().getContentAsString();
        Contracts.assertValid(Contracts.REST_TOKEN, body);
        authorization = "Bearer " + jsonMapper.readTree(body).get("accessToken").asString();
        refreshToken = RefreshCookies.value(login);
    }

    // ---------- 인증 ----------

    @Test
    void 토큰_재발급과_OAuth_코드_교환_응답() throws Exception {
        perform(
                post("/api/v1/auth/refresh").cookie(RefreshCookies.of(refreshToken)),
                status().isOk(),
                Contracts.REST_TOKEN);

        String code = transactionTemplate.execute(tx ->
                authorizationCodeService.create(userRepository.findById(userId).orElseThrow()));
        perform(
                post("/api/v1/auth/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code))),
                status().isOk(),
                Contracts.REST_TOKEN);

        // 일회용 코드 재사용
        perform(
                post("/api/v1/auth/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code))),
                status().isUnauthorized(),
                Contracts.REST_ERROR);
    }

    // ---------- 사용자 ----------

    @Test
    void 내_프로필_조회와_수정_응답() throws Exception {
        JsonNode empty = perform(authorized(get("/api/v1/users/me")), status().isOk(), Contracts.REST_ME);
        assertThat(empty.get("oauthConnections").isEmpty()).isTrue();

        jdbcTemplate.update("""
                INSERT INTO user_oauth_connections (user_idx, provider_idx, oauth2_user_id)
                SELECT ?, idx, ? FROM oauth2_providers WHERE name = 'GOOGLE'
                """, userId, "google-" + UUID.randomUUID());
        String phone =
                "010-" + String.format("%08d", Math.floorMod(UUID.randomUUID().hashCode(), 100_000_000));
        JsonNode updated = perform(
                authorized(patch("/api/v1/users/me"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "계약수정", "phoneNumber", phone, "birthDate", "1998-03-15", "gender", "M"))),
                status().isOk(),
                Contracts.REST_ME);
        assertThat(updated.get("oauthConnections")).hasSize(1);
    }

    // ---------- 공통 오류 ----------

    @Test
    void 입력값_검증_실패_응답() throws Exception {
        JsonNode error = perform(
                post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("loginId", loginId))),
                status().isBadRequest(),
                Contracts.REST_ERROR);
        assertThat(error.get("fieldErrors")).isNotEmpty();
        // JVM 기본 시간대(CI는 UTC)와 무관하게 Asia/Seoul 오프셋 (3-2 문서 1-3)
        assertThat(error.get("timestamp").asString()).endsWith("+09:00");
    }

    @Test
    void 인증_실패_응답() throws Exception {
        perform(get("/api/v1/users/me"), status().isUnauthorized(), Contracts.REST_ERROR);
        perform(
                get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer invalid"),
                status().isUnauthorized(),
                Contracts.REST_ERROR);
        perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("loginId", loginId, "password", "wrong-password"))),
                status().isUnauthorized(),
                Contracts.REST_ERROR);
    }

    // ---------- helpers ----------

    /** 요청을 보내 상태를 확인하고, 응답 본문을 계약으로 검증해 돌려준다. */
    private JsonNode perform(MockHttpServletRequestBuilder request, ResultMatcher expectedStatus, String schema)
            throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(expectedStatus)
                .andReturn()
                .getResponse()
                .getContentAsString();
        Contracts.assertValid(schema, body);
        return jsonMapper.readTree(body);
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, authorization);
    }

    private String json(Object value) {
        return jsonMapper.writeValueAsString(value);
    }
}
