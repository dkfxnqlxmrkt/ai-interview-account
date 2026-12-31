package com.aiinterview.account.user;

import static com.aiinterview.account.support.ApiDocs.DATE;
import static com.aiinterview.account.support.ApiDocs.api;
import static com.aiinterview.account.support.ApiDocs.enumField;
import static com.aiinterview.account.support.ApiDocs.field;
import static com.aiinterview.account.support.ApiDocs.integer;
import static com.aiinterview.account.support.ApiDocs.length;
import static com.aiinterview.account.support.ApiDocs.notBlank;
import static com.aiinterview.account.support.ApiDocs.nullable;
import static com.aiinterview.account.support.ApiDocs.pattern;
import static com.aiinterview.account.support.ApiDocs.requestField;
import static com.epages.restdocs.apispec.Schema.schema;
import static org.springframework.restdocs.payload.JsonFieldType.ARRAY;
import static org.springframework.restdocs.payload.JsonFieldType.BOOLEAN;
import static org.springframework.restdocs.payload.JsonFieldType.STRING;

import com.aiinterview.account.auth.api.AuthRequests;
import com.aiinterview.account.user.api.UserController.UpdateRequest;
import com.aiinterview.account.user.domain.Role;
import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import java.util.List;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.test.web.servlet.ResultHandler;

/** 회원 API({@code /api/v1/users/me})의 명세 설명. 테스트의 요청에 {@code .andDo(UserApiDocs.getMe())}처럼 붙인다. */
public final class UserApiDocs {

    private static final String TAG = "user";
    private static final String LOCAL_DATE_TIME = "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?$";

    private UserApiDocs() {}

    public static ResultHandler getMe() {
        return api(
                "get-me",
                () -> new ResourceSnippetParametersBuilder()
                        .tag(TAG)
                        .summary("내 정보 조회")
                        .responseSchema(schema("UserResponse"))
                        .responseFields(userFields()));
    }

    public static ResultHandler updateMe() {
        return api(
                "update-me",
                () -> new ResourceSnippetParametersBuilder()
                        .tag(TAG)
                        .summary("내 정보 수정")
                        .description(
                                "JSON Merge Patch(RFC 7396). 보내지 않은 항목은 유지하고 null을 보낸 항목은 지운다. name은 null로 보낼 수 없다.")
                        .requestSchema(schema("UpdateMeRequest"))
                        .requestFields(
                                requestField(UpdateRequest.class, "name", STRING, "이름. null이면 400"),
                                requestField(UpdateRequest.class, "phoneNumber", STRING, "전화번호. 숫자와 -로 9~20자"),
                                requestField(UpdateRequest.class, "birthDate", DATE, "생년월일. 오늘보다 앞선 날짜"),
                                requestField(UpdateRequest.class, "gender", STRING, "성별. M 또는 F"))
                        .responseSchema(schema("UserResponse"))
                        .responseFields(userFields()));
    }

    public static ResultHandler changePassword() {
        return api(
                "change-password",
                () -> new ResourceSnippetParametersBuilder()
                        .tag(TAG)
                        .summary("비밀번호 변경")
                        .description("바꾸면 모든 기기의 Refresh Token을 폐기하고 쿠키를 지운다. 현재 비밀번호를 여러 번 틀리면 계정이 잠긴다.")
                        .requestSchema(schema("ChangePasswordRequest"))
                        .requestFields(
                                requestField(AuthRequests.ChangePassword.class, "currentPassword", STRING, "현재 비밀번호"),
                                requestField(AuthRequests.ChangePassword.class, "newPassword", STRING, "새 비밀번호")));
    }

    public static ResultHandler withdraw() {
        return api(
                "withdraw",
                () -> new ResourceSnippetParametersBuilder()
                        .tag(TAG)
                        .summary("회원 탈퇴")
                        .description("계정을 지우고 Refresh Token 쿠키를 지운다. 비밀번호가 있는 계정은 currentPassword, 없는 계정은 email을 보낸다."
                                + " 비밀번호를 여러 번 틀리면 계정이 잠긴다.")
                        .requestSchema(schema("WithdrawRequest"))
                        .requestFields(
                                requestField(
                                        AuthRequests.Withdraw.class,
                                        "currentPassword",
                                        STRING,
                                        "현재 비밀번호. 비밀번호가 있는 계정은 필수"),
                                requestField(
                                        AuthRequests.Withdraw.class, "email", STRING, "가입한 이메일. 비밀번호가 없는 계정은 필수")));
    }

    private static List<FieldDescriptor> userFields() {
        return List.of(
                integer("userId", 1, "회원 번호"),
                length(field("name", STRING, "이름"), 1, 100),
                field("email", STRING, "이메일"),
                nullable(field("phoneNumber", STRING, "전화번호. 입력하지 않았으면 null")),
                nullable(field("birthDate", DATE, "생년월일. 입력하지 않았으면 null")),
                nullable(enumField("gender", List.of("M", "F"), "성별. 입력하지 않았으면 null")),
                enumField("role", Role.class, "권한"),
                pattern(field("createdAt", STRING, "가입 시각. 오프셋 없는 ISO-8601"), LOCAL_DATE_TIME),
                field("hasPassword", BOOLEAN, "비밀번호가 있으면 true. Google로만 가입한 계정은 false"),
                field("oauthConnections", ARRAY, "연결된 소셜 계정. 연동일 오름차순, 없으면 빈 배열"),
                notBlank(field("oauthConnections[].provider", STRING, "제공자. 예: GOOGLE")),
                pattern(field("oauthConnections[].connectedAt", STRING, "연동 시각. 오프셋 없는 ISO-8601"), LOCAL_DATE_TIME));
    }
}
