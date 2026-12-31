package com.aiinterview.account.auth;

import static com.aiinterview.account.support.ApiDocs.api;
import static com.aiinterview.account.support.ApiDocs.enumField;
import static com.aiinterview.account.support.ApiDocs.field;
import static com.aiinterview.account.support.ApiDocs.integer;
import static com.aiinterview.account.support.ApiDocs.length;
import static com.aiinterview.account.support.ApiDocs.notBlank;
import static com.aiinterview.account.support.ApiDocs.nullable;
import static com.aiinterview.account.support.ApiDocs.requestField;
import static com.aiinterview.account.support.ApiDocs.stringArray;
import static com.epages.restdocs.apispec.ResourceDocumentation.headerWithName;
import static com.epages.restdocs.apispec.Schema.schema;
import static org.springframework.restdocs.payload.JsonFieldType.ARRAY;
import static org.springframework.restdocs.payload.JsonFieldType.BOOLEAN;
import static org.springframework.restdocs.payload.JsonFieldType.STRING;

import com.aiinterview.account.auth.api.AuthRequests;
import com.aiinterview.account.auth.api.RefreshTokenCookies;
import com.epages.restdocs.apispec.HeaderDescriptorWithType;
import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.test.web.servlet.ResultHandler;

/** 인증 API({@code /api/v1/auth})와 JWKS의 명세 설명. */
public final class AuthApiDocs {

    private static final String TAG = "auth";
    private static final String EMAIL = "이메일. 이메일 형식";
    private static final String CODE = "메일로 받은 숫자 6자리 인증 코드";
    private static final String REMEMBER_ME = "로그인 상태 유지. 생략하면 false";

    private AuthApiDocs() {}

    public static ResultHandler sendEmailVerification() {
        return api(
                "send-email-verification",
                () -> builder("가입 인증 코드 발송")
                        .description("인증 코드를 메일로 보낸다. 다시 보내려면 잠시 기다려야 한다(429의 Retry-After).")
                        .requestSchema(schema("SendEmailVerificationRequest"))
                        .requestFields(requestField(AuthRequests.SendEmailVerification.class, "email", STRING, EMAIL)));
    }

    public static ResultHandler confirmEmailVerification() {
        return api(
                "confirm-email-verification",
                () -> builder("가입 인증 코드 확인")
                        .description("코드를 여러 번 틀리면 429가 나고 코드를 다시 받아야 한다.")
                        .requestSchema(schema("ConfirmEmailVerificationRequest"))
                        .requestFields(
                                requestField(AuthRequests.ConfirmEmailVerification.class, "email", STRING, EMAIL),
                                requestField(AuthRequests.ConfirmEmailVerification.class, "code", STRING, CODE)));
    }

    public static ResultHandler requestLoginId() {
        return api(
                "request-login-id",
                () -> builder("아이디 찾기 코드 요청")
                        .description("가입하지 않은 이메일도 204다. 이때 메일은 보내지 않는다.")
                        .requestSchema(schema("RequestLoginIdRequest"))
                        .requestFields(requestField(AuthRequests.RequestLoginId.class, "email", STRING, EMAIL)));
    }

    public static ResultHandler confirmLoginId() {
        return api(
                "confirm-login-id",
                () -> builder("아이디 찾기 코드 확인")
                        .description("코드를 확인하고 아이디를 돌려준다. 코드는 한 번만 쓸 수 있다.")
                        .requestSchema(schema("ConfirmCodeRequest"))
                        .requestFields(confirmCodeFields())
                        .responseSchema(schema("LoginIdResponse"))
                        .responseFields(
                                nullable(length(field("loginId", STRING, "아이디. Google로만 가입한 계정은 null"), 1, 50)),
                                stringArray("oauthProviders", "연결된 소셜 로그인 제공자. 예: GOOGLE. 연동일 오름차순, 없으면 빈 배열")));
    }

    public static ResultHandler requestPasswordReset() {
        return api(
                "request-password-reset",
                () -> builder("비밀번호 재설정 코드 요청")
                        .description("아이디와 이메일이 같은 계정의 것이 아니어도 204다. 이때 메일은 보내지 않는다.")
                        .requestSchema(schema("RequestPasswordResetRequest"))
                        .requestFields(
                                requestField(AuthRequests.RequestPasswordReset.class, "loginId", STRING, "아이디"),
                                requestField(AuthRequests.RequestPasswordReset.class, "email", STRING, EMAIL)));
    }

    public static ResultHandler confirmPasswordReset() {
        return api(
                "confirm-password-reset",
                () -> builder("비밀번호 재설정 코드 확인")
                        .description("새 비밀번호를 받기 전에 코드가 맞는지 확인한다.")
                        .requestSchema(schema("ConfirmCodeRequest"))
                        .requestFields(confirmCodeFields()));
    }

    public static ResultHandler completePasswordReset() {
        return api(
                "complete-password-reset",
                () -> builder("비밀번호 재설정")
                        .description("확인을 마친 코드로 새 비밀번호를 정한다. 모든 기기의 Refresh Token을 폐기하고 로그인 잠금을 푼다.")
                        .requestSchema(schema("CompletePasswordResetRequest"))
                        .requestFields(
                                requestField(AuthRequests.CompletePasswordReset.class, "email", STRING, EMAIL),
                                requestField(AuthRequests.CompletePasswordReset.class, "code", STRING, CODE),
                                requestField(
                                        AuthRequests.CompletePasswordReset.class, "newPassword", STRING, "새 비밀번호")));
    }

    public static ResultHandler signup() {
        return api(
                "signup",
                () -> builder("회원가입")
                        .description("이메일 인증을 마친 뒤에 가입할 수 있다.")
                        .requestSchema(schema("SignupRequest"))
                        .requestFields(
                                requestField(AuthRequests.Signup.class, "loginId", STRING, "아이디"),
                                requestField(AuthRequests.Signup.class, "password", STRING, "비밀번호"),
                                requestField(AuthRequests.Signup.class, "name", STRING, "이름"),
                                requestField(AuthRequests.Signup.class, "email", STRING, "인증을 마친 이메일. 이메일 형식"))
                        .responseSchema(schema("SignupResponse"))
                        .responseFields(integer("userId", 1, "회원 번호")));
    }

    public static ResultHandler login() {
        return api(
                "login",
                () -> issuesTokens(builder("로그인"))
                        .description("비밀번호를 여러 번 틀리면 계정이 잠긴다.")
                        .requestSchema(schema("LoginRequest"))
                        .requestFields(
                                requestField(AuthRequests.Login.class, "loginId", STRING, "아이디"),
                                requestField(AuthRequests.Login.class, "password", STRING, "비밀번호"),
                                requestField(AuthRequests.Login.class, "rememberMe", BOOLEAN, REMEMBER_ME)));
    }

    public static ResultHandler refresh() {
        return api(
                "refresh",
                () -> issuesTokens(builder("토큰 재발급"))
                        .description("본문 없이 Refresh Token 쿠키로 새 토큰을 받는다. 쿠키가 없으면 401이다.")
                        .requestHeaders(refreshTokenCookie()));
    }

    public static ResultHandler logout() {
        return api(
                "logout",
                () -> builder("로그아웃")
                        .description("Refresh Token을 폐기하고 쿠키를 지운다. 쿠키가 없어도 204다.")
                        .requestHeaders(refreshTokenCookie())
                        .responseHeaders(headerWithName(HttpHeaders.SET_COOKIE).description("Refresh Token 쿠키를 지운다")));
    }

    public static ResultHandler exchangeOAuth2Code() {
        return api(
                "exchange-oauth2-code",
                () -> issuesTokens(builder("Google 로그인 코드 교환"))
                        .description("Google 로그인 뒤 화면 주소로 받은 일회용 코드를 토큰으로 바꾼다.")
                        .requestSchema(schema("OAuth2TokenRequest"))
                        .requestFields(
                                requestField(AuthRequests.OAuth2Token.class, "code", STRING, "일회용 코드"),
                                requestField(AuthRequests.OAuth2Token.class, "rememberMe", BOOLEAN, REMEMBER_ME)));
    }

    public static ResultHandler linkOAuth2() {
        return api(
                "link-oauth2",
                () -> issuesTokens(builder("Google 계정 연결"))
                        .description("기존 계정의 비밀번호를 확인하고 Google 계정을 연결한다. 비밀번호를 여러 번 틀리면 계정이 잠긴다.")
                        .requestSchema(schema("OAuth2LinkRequest"))
                        .requestFields(
                                requestField(
                                        AuthRequests.OAuth2Link.class,
                                        "linkToken",
                                        STRING,
                                        "Google 로그인 뒤 화면 주소로 받은 연결 대기 토큰"),
                                requestField(AuthRequests.OAuth2Link.class, "password", STRING, "기존 계정의 비밀번호"),
                                requestField(AuthRequests.OAuth2Link.class, "rememberMe", BOOLEAN, REMEMBER_ME)));
    }

    public static ResultHandler jwks() {
        return api(
                "get-jwks",
                () -> new ResourceSnippetParametersBuilder()
                        .tag("internal")
                        .summary("Access Token 검증용 공개키")
                        .description("클러스터 안의 서비스만 부른다. 인증이 없고 Ingress에 열지 않는다. 공개키만 담는다.")
                        .responseSchema(schema("JwksResponse"))
                        .responseFields(
                                field("keys", ARRAY, "공개키 목록. 현재 키가 먼저 온다"),
                                enumField("keys[].kty", List.of("RSA"), "키 종류"),
                                enumField("keys[].use", List.of("sig"), "용도"),
                                enumField("keys[].alg", List.of("RS256"), "서명 알고리즘"),
                                notBlank(field("keys[].kid", STRING, "키 번호. 토큰 헤더의 kid와 같다")),
                                notBlank(field("keys[].n", STRING, "RSA modulus (Base64url)")),
                                notBlank(field("keys[].e", STRING, "RSA exponent (Base64url)"))));
    }

    private static ResourceSnippetParametersBuilder builder(String summary) {
        return new ResourceSnippetParametersBuilder().tag(TAG).summary(summary);
    }

    private static List<FieldDescriptor> confirmCodeFields() {
        return List.of(
                requestField(AuthRequests.ConfirmCode.class, "email", STRING, EMAIL),
                requestField(AuthRequests.ConfirmCode.class, "code", STRING, CODE));
    }

    /** 토큰을 발급하는 응답. Refresh Token은 본문에 없고 쿠키로만 준다. */
    private static ResourceSnippetParametersBuilder issuesTokens(ResourceSnippetParametersBuilder builder) {
        return builder.responseSchema(schema("TokenResponse"))
                .responseFields(
                        notBlank(field("accessToken", STRING, "Access Token(JWT)")),
                        enumField("tokenType", List.of("Bearer"), "토큰 종류"),
                        integer("expiresIn", 1, "Access Token 만료까지 남은 초"))
                .responseHeaders(headerWithName(HttpHeaders.SET_COOKIE)
                        .description("Refresh Token 쿠키(" + RefreshTokenCookies.NAME
                                + "). HttpOnly, SameSite=Strict, Path=/api/v1/auth. 로그인 상태 유지가 아니면 Max-Age가 없다"));
    }

    /** 도구에는 쿠키 매개변수가 없어 헤더로 적는다. {@code build.gradle}의 {@code openapi3}가 {@code in: cookie}로 바꾼다. */
    private static HeaderDescriptorWithType refreshTokenCookie() {
        return headerWithName(RefreshTokenCookies.NAME)
                .description("로그인할 때 받은 Refresh Token 쿠키")
                .optional();
    }
}
