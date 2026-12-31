package com.aiinterview.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.aiinterview.account.support.IntegrationTest;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 서버에 등록된 API가 {@code openapi.json}에 모두 있는지 확인한다. 전체 테스트 뒤에 만든 명세를 봐야 하므로 {@code test}가 아니라
 * {@code ./gradlew openApiTest}에서 돈다. {@code check}·{@code build}에 들어 있다.
 */
@IntegrationTest
@Tag("openapi")
class OpenApiCoverageTest {

    /** 아직 문서화하지 않은 API. AIS-112에서 비운다. 새 API는 여기에 넣지 말고 문서화한다. ({@code docs/openapi.md}) */
    private static final Set<String> NOT_DOCUMENTED_YET = Set.of(
            "GET /.well-known/jwks.json",
            "GET /api/v1/admin/users",
            "GET /internal/v1/users/{userId}/contact",
            "PATCH /api/v1/admin/users/{userId}/unlock",
            "POST /api/v1/auth/email-verifications",
            "POST /api/v1/auth/email-verifications/confirm",
            "POST /api/v1/auth/login",
            "POST /api/v1/auth/login-id-recovery",
            "POST /api/v1/auth/login-id-recovery/confirm",
            "POST /api/v1/auth/logout",
            "POST /api/v1/auth/oauth2/link",
            "POST /api/v1/auth/oauth2/token",
            "POST /api/v1/auth/password-reset",
            "POST /api/v1/auth/password-reset/complete",
            "POST /api/v1/auth/password-reset/confirm",
            "POST /api/v1/auth/refresh",
            "POST /api/v1/auth/signup");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    @Autowired
    JsonMapper jsonMapper;

    @Test
    void 서버의_API는_모두_명세에_있거나_예외_목록에_있다() {
        Set<String> server = serverApis();
        Set<String> documented = documentedApis();
        assertThat(server).isNotEmpty();

        assertThat(minus(minus(server, documented), NOT_DOCUMENTED_YET))
                .as("명세에 성공 응답이 없는 API. 통합 테스트의 요청에 문서화를 붙인다 (docs/openapi.md)")
                .isEmpty();
        assertThat(minus(documented, server)).as("명세에는 있지만 서버에 없는 API").isEmpty();
        assertThat(NOT_DOCUMENTED_YET.stream().filter(documented::contains))
                .as("이미 문서화한 API. NOT_DOCUMENTED_YET에서 지운다")
                .isEmpty();
        assertThat(minus(NOT_DOCUMENTED_YET, server))
                .as("서버에 없는 API. NOT_DOCUMENTED_YET에서 지운다")
                .isEmpty();
    }

    /** 이 서비스의 컨트롤러만 본다. Spring이 등록하는 {@code /error}와 actuator는 뺀다. */
    private Set<String> serverApis() {
        return handlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue()
                        .getBeanType()
                        .getPackageName()
                        .startsWith(AccountApplication.class.getPackageName()))
                .flatMap(entry -> {
                    Set<RequestMethod> methods =
                            entry.getKey().getMethodsCondition().getMethods();
                    // 메서드를 정하지 않은 API는 문서화할 수 없으므로 ANY로 남겨 실패시킨다.
                    Stream<String> names = methods.isEmpty()
                            ? Stream.of("ANY")
                            : methods.stream().map(RequestMethod::name);
                    return names.flatMap(
                            name -> entry.getKey().getPatternValues().stream().map(path -> name + " " + path));
                })
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** 성공 응답(2xx·3xx)까지 문서화한 API. 오류 응답만 있으면 빠진 것으로 본다. */
    private Set<String> documentedApis() {
        JsonNode paths = jsonMapper
                .readTree(Path.of(System.getProperty("openapi.file")).toFile())
                .get("paths");
        return paths.propertyStream()
                .flatMap(path -> path.getValue()
                        .propertyStream()
                        .filter(method -> method.getValue().get("responses").propertyNames().stream()
                                .anyMatch(status -> status.startsWith("2") || status.startsWith("3")))
                        .map(method -> method.getKey().toUpperCase() + " " + path.getKey()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> minus(Set<String> all, Set<String> excluded) {
        Set<String> rest = new TreeSet<>(all);
        rest.removeAll(excluded);
        return rest;
    }
}
