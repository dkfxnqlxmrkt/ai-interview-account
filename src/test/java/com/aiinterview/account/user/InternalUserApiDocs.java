package com.aiinterview.account.user;

import static com.aiinterview.account.support.ApiDocs.api;
import static com.aiinterview.account.support.ApiDocs.field;
import static com.aiinterview.account.support.ApiDocs.length;
import static com.aiinterview.account.support.ApiDocs.notBlank;
import static com.aiinterview.account.support.ApiDocs.pathId;
import static com.epages.restdocs.apispec.Schema.schema;
import static org.springframework.restdocs.payload.JsonFieldType.STRING;

import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import org.springframework.test.web.servlet.ResultHandler;

/** 내부 계정 API({@code /internal/v1/users})의 명세 설명. */
public final class InternalUserApiDocs {

    private InternalUserApiDocs() {}

    public static ResultHandler getContact() {
        return api(
                "get-user-contact",
                () -> new ResourceSnippetParametersBuilder()
                        .tag("internal")
                        .summary("회원 연락처 조회")
                        .description("클러스터 안의 서비스만 부른다. 인증이 없고 Ingress에 열지 않는다.")
                        .pathParameters(pathId("userId", "회원 번호"))
                        .responseSchema(schema("UserContactResponse"))
                        .responseFields(
                                notBlank(field("email", STRING, "이메일")), length(field("name", STRING, "이름"), 1, 100)));
    }
}
