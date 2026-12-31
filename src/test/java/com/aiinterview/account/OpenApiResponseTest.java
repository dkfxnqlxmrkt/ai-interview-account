package com.aiinterview.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.aiinterview.account.support.ApiResponseRecorder.ApiResponse;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.dialect.Dialects;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 통합 테스트가 받은 실제 응답이 명세에 맞는지 검사한다. 저장한 파일이 아니라 방금 만든 명세로 검사하므로 필드를 추가해도 명세를 먼저 고칠 필요가 없다. {@code
 * ./gradlew openApiTest}에서 돈다.
 */
@Tag("openapi")
class OpenApiResponseTest {

    private static final String SPEC_ID = "https://openapi.ai-interview/account.json";
    private static final JsonMapper JSON = JsonMapper.shared();

    JsonNode spec;
    SchemaRegistry schemas;

    @BeforeEach
    void setUp() throws IOException {
        String text = Files.readString(Path.of(System.getProperty("openapi.file")));
        spec = JSON.readTree(text);
        schemas = SchemaRegistry.withDialect(
                Dialects.getOpenApi30(),
                builder -> builder.schemas(Map.of(SPEC_ID, text))
                        .schemaRegistryConfig(SchemaRegistryConfig.builder()
                                .formatAssertionsEnabled(true)
                                .build()));
    }

    @Test
    void 실제_응답은_모두_명세에_맞는다() throws IOException {
        List<ApiResponse> responses = Files.readAllLines(Path.of(System.getProperty("api.responses.file"))).stream()
                .map(line -> JSON.readValue(line, ApiResponse.class))
                .toList();
        assertThat(responses)
                .filteredOn(response -> operation(response).isPresent())
                .isNotEmpty();

        assertThat(responses.stream().flatMap(this::violations).distinct())
                .as("명세에 맞지 않는 실제 응답 (docs/openapi.md)")
                .isEmpty();
    }

    /** 명세에 없는 API의 응답은 넘어간다. 빠진 API는 {@link OpenApiCoverageTest}가 찾는다. */
    private Stream<String> violations(ApiResponse response) {
        return operation(response)
                .map(operation -> check(operation, response))
                .orElseGet(Stream::empty)
                .map(problem ->
                        "%s %s %d: %s".formatted(response.method(), response.path(), response.status(), problem));
    }

    private Stream<String> check(JsonNode operation, ApiResponse response) {
        JsonNode documented = operation.get("responses").get(String.valueOf(response.status()));
        if (documented == null) {
            return Stream.of("명세에 없는 상태. 이 응답에 문서화를 붙인다. 본문: " + response.body());
        }
        JsonNode content = documented.path("content").path("application/json");
        if (content.isMissingNode() || response.body().isEmpty()) {
            return content.isMissingNode() && response.body().isEmpty() ? Stream.of() : Stream.of("본문의 유무가 명세와 다르다");
        }
        String schema = content.get("schema").get("$ref").asString();
        Stream<String> invalid =
                schemas
                        .getSchema(SchemaLocation.of(SPEC_ID + schema))
                        .validate(response.body(), InputFormat.JSON)
                        .stream()
                        .map(error -> error.getInstanceLocation() + ": " + error.getMessage());
        return Stream.concat(invalid, undocumentedError(content, response));
    }

    /** 오류 코드는 공통 enum에 있어도 그 API의 예시에 없으면 문서화하지 않은 것이다. */
    private static Stream<String> undocumentedError(JsonNode content, ApiResponse response) {
        if (response.status() < 400) {
            return Stream.of();
        }
        String code = JSON.readTree(response.body()).path("code").asString("");
        boolean documented = content.get("examples")
                .valueStream()
                .anyMatch(example -> code.equals(example.at("/value/code").asString("")));
        return documented ? Stream.of() : Stream.of("명세에 없는 오류 코드 " + code + ". 이 응답에 문서화를 붙인다");
    }

    private Optional<JsonNode> operation(ApiResponse response) {
        PathContainer path = PathContainer.parsePath(response.path());
        return spec.get("paths").propertyNames().stream()
                .map(PathPatternParser.defaultInstance::parse)
                .filter(pattern -> pattern.matches(path))
                .sorted()
                .map(PathPattern::getPatternString)
                .findFirst()
                .map(template ->
                        spec.get("paths").get(template).get(response.method().toLowerCase()));
    }
}
