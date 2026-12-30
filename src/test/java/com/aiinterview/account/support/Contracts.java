package com.aiinterview.account.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * backend의 레포 간 계약(JSON Schema)으로 JSON 문서를 검증한다. 폴더는 {@code build.gradle}이 {@code contracts.dir}로 넘긴다.
 *
 * <p>경로는 계약 폴더 기준 상대 경로다(예: {@code events/user.withdrawn.schema.json}). {@code format}(uuid·date-time)도 검사한다.
 */
public final class Contracts {

    // 이벤트
    public static final String USER_WITHDRAWN = "events/user.withdrawn.schema.json";

    // REST
    public static final String REST_TOKEN = "rest/auth/token.response.schema.json";
    public static final String REST_SIGNUP = "rest/auth/signup.response.schema.json";
    public static final String REST_LOGIN_ID_RECOVERY = "rest/auth/login-id-recovery.response.schema.json";
    public static final String REST_ME = "rest/users/me.response.schema.json";
    public static final String REST_ERROR = "rest/common/error.response.schema.json";

    // 내부 REST
    public static final String INTERNAL_USER_CONTACT = "internal/users/contact.response.schema.json";

    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12,
            builder -> builder.schemaRegistryConfig(
                    SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build()));
    private static final Map<String, Schema> SCHEMAS = new ConcurrentHashMap<>();

    private Contracts() {}

    /** 위반 목록(위치와 메시지). 맞으면 빈 목록 */
    public static List<String> validate(String schemaPath, String json) {
        return schema(schemaPath).validate(json, InputFormat.JSON).stream()
                .map(error -> error.getInstanceLocation() + ": " + error.getMessage())
                .toList();
    }

    /** 문서가 계약에 맞지 않으면 위반 목록과 함께 실패한다. */
    public static void assertValid(String schemaPath, String json) {
        assertThat(validate(schemaPath, json))
                .as("계약 %s 위반. 문서: %s", schemaPath, json)
                .isEmpty();
    }

    /** 계약 폴더의 파일을 읽는다. */
    private static String read(String path) {
        try {
            return Files.readString(Path.of(System.getProperty("contracts.dir"), path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Schema schema(String schemaPath) {
        return SCHEMAS.computeIfAbsent(schemaPath, path -> {
            Schema schema = REGISTRY.getSchema(read(path), InputFormat.JSON);
            schema.initializeValidators();
            return schema;
        });
    }
}
