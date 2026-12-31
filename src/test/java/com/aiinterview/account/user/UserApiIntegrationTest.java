package com.aiinterview.account.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aiinterview.account.auth.application.AuthService;
import com.aiinterview.account.auth.application.OAuth2LoginService;
import com.aiinterview.account.auth.application.OAuth2UserInfo;
import com.aiinterview.account.auth.application.TokenService;
import com.aiinterview.account.support.IntegrationTest;
import com.aiinterview.account.support.TestUsers;
import com.aiinterview.account.user.domain.User;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultHandler;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@IntegrationTest
class UserApiIntegrationTest {

    private static final String LOCAL_DATE_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    AuthService authService;

    @Autowired
    OAuth2LoginService oauth2LoginService;

    @Autowired
    TokenService tokenService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 일반_가입_사용자는_소셜_연동_목록이_빈_배열이다() throws Exception {
        String loginId = uniqueLoginId();
        TestUsers.markEmailVerified(jdbcTemplate, loginId + "@example.com");
        authService.signup(loginId, "password123", "테스터", loginId + "@example.com");
        String token = bearer(authService.login(loginId, "password123", false).accessToken());

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.oauthConnections").isArray())
                .andExpect(jsonPath("$.oauthConnections").isEmpty());
    }

    @Test
    void 구글_연동_사용자는_제공자와_연동일이_보이고_소셜_계정_식별자는_보이지_않는다() throws Exception {
        User user =
                oauth2LoginService.loginOrRegister(googleUser(uniqueEmail())).user();
        String token = bearer(tokenService.issue(user, false).accessToken());

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.oauthConnections.length()").value(1))
                .andExpect(jsonPath("$.oauthConnections[0].provider").value("GOOGLE"))
                .andExpect(jsonPath("$.oauthConnections[0].connectedAt").value(matchesPattern(LOCAL_DATE_TIME)))
                .andExpect(jsonPath("$.oauthConnections[0].oauth2UserId").doesNotExist())
                .andExpect(jsonPath("$.oauthConnections[0].providerUserId").doesNotExist())
                .andExpect(jsonPath("$..oauth2UserId").isEmpty())
                .andDo(UserApiDocs.getMe());
    }

    @Test
    void 일반_가입_후_구글을_연결하면_연동_정보가_보인다() throws Exception {
        String loginId = uniqueLoginId();
        String email = uniqueEmail();
        TestUsers.markEmailVerified(jdbcTemplate, email);
        authService.signup(loginId, "password123", "기존회원", email);
        oauth2LoginService.loginOrRegister(googleUser(email));
        String token = bearer(authService.login(loginId, "password123", false).accessToken());

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.oauthConnections.length()").value(1))
                .andExpect(jsonPath("$.oauthConnections[0].provider").value("GOOGLE"));
    }

    @Test
    void 내_정보_수정_응답에도_소셜_연동_목록이_포함된다() throws Exception {
        User user =
                oauth2LoginService.loginOrRegister(googleUser(uniqueEmail())).user();
        String token = bearer(tokenService.issue(user, false).accessToken());

        mockMvc.perform(patch("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(Map.of("name", "새이름"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("새이름"))
                .andExpect(jsonPath("$.oauthConnections.length()").value(1))
                .andExpect(jsonPath("$.oauthConnections[0].provider").value("GOOGLE"))
                .andExpect(jsonPath("$.oauthConnections[0].connectedAt").value(matchesPattern(LOCAL_DATE_TIME)))
                .andDo(UserApiDocs.updateMe());
    }

    @Test
    void 선택_항목을_null로_보내면_삭제된다() throws Exception {
        String token = signupToken();
        patchMe(token, """
                        {"phoneNumber": "%s", "birthDate": "1998-03-15", "gender": "F"}
                        """.formatted(uniquePhone()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gender").value("F"));

        patchMe(token, """
                        {"phoneNumber": null, "birthDate": null, "gender": null}
                        """).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("테스터"))
                .andExpect(jsonPath("$.phoneNumber").value(nullValue()))
                .andExpect(jsonPath("$.birthDate").value(nullValue()))
                .andExpect(jsonPath("$.gender").value(nullValue()));
    }

    @Test
    void 요청에_없는_항목은_유지된다() throws Exception {
        String token = signupToken();
        String phone = uniquePhone();
        patchMe(token, """
                        {"phoneNumber": "%s", "birthDate": "1998-03-15", "gender": "M"}
                        """.formatted(phone)).andExpect(status().isOk());

        patchMe(token, """
                        {"name": "새이름"}
                        """).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("새이름"))
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.birthDate").value("1998-03-15"))
                .andExpect(jsonPath("$.gender").value("M"));
    }

    @Test
    void 허용되지_않은_성별은_400이다() throws Exception {
        patchMe(signupToken(), """
                        {"gender": "X"}
                        """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("gender"))
                .andDo(UserApiDocs.updateMe());
    }

    @Test
    void 다른_사용자의_전화번호로_바꾸면_409이다() throws Exception {
        String body = """
                {"phoneNumber": "%s"}
                """.formatted(uniquePhone());
        patchMe(signupToken(), body).andExpect(status().isOk());

        patchMe(signupToken(), body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_PHONE_NUMBER"))
                .andDo(UserApiDocs.updateMe());
    }

    @Test
    void 토큰이_없거나_서명이_틀리면_401이다() throws Exception {
        // RS256 JWT 모양이지만 서명이 틀린 토큰
        String invalid = "Bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.c2ln";
        Map<MockHttpServletRequestBuilder, ResultHandler> requests = Map.of(
                get("/api/v1/users/me"),
                UserApiDocs.getMe(),
                patch("/api/v1/users/me").content("{\"name\": \"새이름\"}"),
                UserApiDocs.updateMe(),
                put("/api/v1/users/me/password")
                        .content("{\"currentPassword\": \"password123\", \"newPassword\": \"newPassword456\"}"),
                UserApiDocs.changePassword(),
                post("/api/v1/users/me/withdrawal").content("{\"currentPassword\": \"password123\"}"),
                UserApiDocs.withdraw());

        for (var request : requests.entrySet()) {
            request.getKey().contentType(MediaType.APPLICATION_JSON);
            mockMvc.perform(request.getKey())
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                    .andDo(request.getValue());
            mockMvc.perform(request.getKey().header(HttpHeaders.AUTHORIZATION, invalid))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                    .andDo(request.getValue());
        }
    }

    @Test
    void 탈퇴한_사용자의_토큰으로_조회하거나_수정하면_404이다() throws Exception {
        User user =
                oauth2LoginService.loginOrRegister(googleUser(uniqueEmail())).user();
        String token = bearer(tokenService.issue(user, false).accessToken());
        authService.withdraw(user.getId(), null, user.getEmail());

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
                .andDo(UserApiDocs.getMe());
        patchMe(token, "{\"name\": \"새이름\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
                .andDo(UserApiDocs.updateMe());
    }

    @Test
    void 이름을_null로_보내면_400이다() throws Exception {
        patchMe(signupToken(), """
                        {"name": null}
                        """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
    }

    @Test
    void 허용되지_않은_성별은_DB에_저장할_수_없다() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO users (name, email, gender) VALUES (?, ?, ?)", "제약", uniqueEmail(), "X"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_users_gender");
    }

    private ResultActions patchMe(String token, String body) throws Exception {
        return mockMvc.perform(patch("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String signupToken() {
        String loginId = uniqueLoginId();
        TestUsers.markEmailVerified(jdbcTemplate, loginId + "@example.com");
        authService.signup(loginId, "password123", "테스터", loginId + "@example.com");
        return bearer(authService.login(loginId, "password123", false).accessToken());
    }

    private static String uniquePhone() {
        return "010-" + String.format("%08d", Math.floorMod(UUID.randomUUID().hashCode(), 100_000_000));
    }

    private OAuth2UserInfo googleUser(String email) {
        return new OAuth2UserInfo("GOOGLE", "google-" + UUID.randomUUID(), email, true, "구글사용자", null);
    }

    private static String bearer(String accessToken) {
        return "Bearer " + accessToken;
    }

    private static String uniqueEmail() {
        return "g_" + UUID.randomUUID().toString().substring(0, 12) + "@gmail.com";
    }

    private static String uniqueLoginId() {
        return "user_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
