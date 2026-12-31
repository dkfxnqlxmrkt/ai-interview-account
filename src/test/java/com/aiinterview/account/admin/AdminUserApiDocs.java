package com.aiinterview.account.admin;

import static com.aiinterview.account.support.ApiDocs.LOCAL_DATE_TIME;
import static com.aiinterview.account.support.ApiDocs.api;
import static com.aiinterview.account.support.ApiDocs.enumField;
import static com.aiinterview.account.support.ApiDocs.field;
import static com.aiinterview.account.support.ApiDocs.integer;
import static com.aiinterview.account.support.ApiDocs.integerQuery;
import static com.aiinterview.account.support.ApiDocs.length;
import static com.aiinterview.account.support.ApiDocs.nullable;
import static com.aiinterview.account.support.ApiDocs.pathId;
import static com.aiinterview.account.support.ApiDocs.pattern;
import static com.epages.restdocs.apispec.Schema.schema;
import static org.springframework.restdocs.payload.JsonFieldType.ARRAY;
import static org.springframework.restdocs.payload.JsonFieldType.BOOLEAN;
import static org.springframework.restdocs.payload.JsonFieldType.STRING;

import com.aiinterview.account.global.api.PageResponse;
import com.aiinterview.account.user.domain.Role;
import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.test.web.servlet.ResultHandler;

/** 관리자 회원 관리 API({@code /api/v1/admin/users})의 명세 설명. */
public final class AdminUserApiDocs {

    private static final String TAG = "admin";

    private AdminUserApiDocs() {}

    public static ResultHandler getUsers() {
        return api(
                "get-users",
                () -> new ResourceSnippetParametersBuilder()
                        .tag(TAG)
                        .summary("회원 목록 조회")
                        .description("관리자(ROLE_ADMIN)만 부를 수 있다. 가입일 내림차순.")
                        .queryParameters(
                                integerQuery("page", 0, 0, PageResponse.MAX_PAGE, "페이지 번호. 0부터 시작"),
                                integerQuery("size", 20, 1, PageResponse.MAX_PAGE_SIZE, "페이지 크기"))
                        .responseSchema(schema("AdminUserPageResponse"))
                        .responseFields(Stream.concat(
                                        Stream.of(
                                                field("content", ARRAY, "회원 목록. 없으면 빈 배열"),
                                                integer("page", 0, "페이지 번호. 0부터 시작"),
                                                integer("size", 1, PageResponse.MAX_PAGE_SIZE, "페이지 크기"),
                                                integer("totalElements", 0, "전체 회원 수"),
                                                integer("totalPages", 0, "전체 페이지 수")),
                                        userFields("content[].").stream())
                                .toList()));
    }

    public static ResultHandler unlock() {
        return api(
                "unlock-user",
                () -> new ResourceSnippetParametersBuilder()
                        .tag(TAG)
                        .summary("로그인 잠금 해제")
                        .description("관리자(ROLE_ADMIN)만 부를 수 있다. 잠기지 않은 회원도 200이다.")
                        .pathParameters(pathId("userId", "회원 번호"))
                        .responseSchema(schema("AdminUserResponse"))
                        .responseFields(userFields("")));
    }

    private static List<FieldDescriptor> userFields(String prefix) {
        return List.of(
                integer(prefix + "userId", 1, "회원 번호"),
                length(field(prefix + "name", STRING, "이름"), 1, 100),
                field(prefix + "email", STRING, "이메일"),
                enumField(prefix + "role", Role.class, "권한"),
                nullable(length(field(prefix + "loginId", STRING, "아이디. Google로만 가입한 회원은 null"), 1, 50)),
                field(prefix + "locked", BOOLEAN, "지금 잠겨 있으면 true"),
                nullable(pattern(
                        field(prefix + "lockedAt", STRING, "잠긴 시각. 오프셋 없는 ISO-8601. 잠겨 있지 않으면 null"), LOCAL_DATE_TIME)),
                pattern(field(prefix + "createdAt", STRING, "가입 시각. 오프셋 없는 ISO-8601"), LOCAL_DATE_TIME));
    }
}
