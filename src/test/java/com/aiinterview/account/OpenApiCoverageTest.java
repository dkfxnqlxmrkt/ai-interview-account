package com.aiinterview.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.aiinterview.account.support.IntegrationTest;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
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

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    @Autowired
    JsonMapper jsonMapper;

    @Test
    void 서버의_API는_모두_명세에_있다() {
        Set<String> server = serverApis();
        Set<String> documented = documentedApis();
        assertThat(server).isNotEmpty();

        assertThat(minus(server, documented))
                .as("명세에 성공 응답이 없는 API. 통합 테스트의 요청에 문서화를 붙인다 (docs/openapi.md)")
                .isEmpty();
        assertThat(minus(documented, server)).as("명세에는 있지만 서버에 없는 API").isEmpty();
    }

    @Test
    void 요청_본문의_필수_여부가_서버와_같다() {
        Set<String> required = apis(handler -> Arrays.stream(handler.getMethodParameters())
                .map(parameter -> parameter.getParameterAnnotation(RequestBody.class))
                .anyMatch(body -> body != null && body.required()));

        assertThat(documentedApis(operation ->
                        operation.path("requestBody").path("required").asBoolean(false)))
                .as("요청 본문이 필수인 API. 다르면 build.gradle의 openapi3 후처리를 고친다")
                .isNotEmpty()
                .isEqualTo(required);
    }

    private Set<String> serverApis() {
        return apis(handler -> true);
    }

    /** 이 서비스의 컨트롤러만 본다. Spring이 등록하는 {@code /error}와 actuator는 뺀다. */
    private Set<String> apis(Predicate<HandlerMethod> filter) {
        return handlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue()
                        .getBeanType()
                        .getPackageName()
                        .startsWith(AccountApplication.class.getPackageName()))
                .filter(entry -> filter.test(entry.getValue()))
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
        return documentedApis(operation -> operation.get("responses").propertyNames().stream()
                .anyMatch(status -> status.startsWith("2") || status.startsWith("3")));
    }

    private Set<String> documentedApis(Predicate<JsonNode> filter) {
        JsonNode paths = jsonMapper
                .readTree(Path.of(System.getProperty("openapi.file")).toFile())
                .get("paths");
        return paths.propertyStream()
                .flatMap(path -> path.getValue()
                        .propertyStream()
                        .filter(method -> filter.test(method.getValue()))
                        .map(method -> method.getKey().toUpperCase() + " " + path.getKey()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> minus(Set<String> all, Set<String> excluded) {
        Set<String> rest = new TreeSet<>(all);
        rest.removeAll(excluded);
        return rest;
    }
}
