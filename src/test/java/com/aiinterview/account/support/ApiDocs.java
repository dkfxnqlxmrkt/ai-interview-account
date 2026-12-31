package com.aiinterview.account.support;

import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static com.epages.restdocs.apispec.Schema.schema;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest;
import static org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.snippet.Attributes.key;

import com.aiinterview.account.global.error.ErrorCode;
import com.epages.restdocs.apispec.EnumFields;
import com.epages.restdocs.apispec.ResourceSnippetParameters;
import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.metadata.ConstraintDescriptor;
import jakarta.validation.metadata.PropertyDescriptor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.restdocs.constraints.Constraint;
import org.springframework.restdocs.operation.OperationRequest;
import org.springframework.restdocs.operation.OperationRequestFactory;
import org.springframework.restdocs.operation.OperationResponse;
import org.springframework.restdocs.operation.OperationResponseFactory;
import org.springframework.restdocs.operation.preprocess.OperationPreprocessor;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.restdocs.payload.JsonFieldType;
import org.springframework.test.web.servlet.ResultHandler;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** 통합 테스트의 요청·응답을 OpenAPI 명세로 남긴다. 작성 규칙은 {@code docs/openapi.md}에 있다. */
public final class ApiDocs {

    /** 도구가 형식({@code format: date}, {@code enum})을 적게 하는 필드 타입. {@link JsonFieldType}에는 없다. */
    public static final String DATE = "date";

    private static final String ENUM = "enum";

    /** 도구가 본문 필드에서 읽는 제약 이름. {@code jakarta.*}는 읽지 못한다. */
    private static final String CONSTRAINTS = "validationConstraints";

    private static final String NOT_NULL = "javax.validation.constraints.NotNull";
    private static final String NOT_BLANK = "javax.validation.constraints.NotBlank";
    private static final String SIZE = "javax.validation.constraints.Size";
    private static final String LENGTH = "org.hibernate.validator.constraints.Length";
    private static final String PATTERN = "javax.validation.constraints.Pattern";
    private static final String MIN = "javax.validation.constraints.Min";
    private static final String MAX = "javax.validation.constraints.Max";

    /** 실행할 때마다 달라지는 값. 명세의 예시가 매번 같도록 이름과 타입이 같은 필드를 이 값으로 바꾼다. */
    private static final Map<String, Object> FIXED_VALUES = Map.of(
            "userId", 1,
            "email", "user@example.com",
            "phoneNumber", "010-1234-5678",
            "createdAt", "2026-01-01T09:00:00",
            "connectedAt", "2026-01-01T09:00:00",
            "timestamp", "2026-01-01T09:00:00+09:00",
            "traceId", "0123456789abcdef");

    /** 인증이 필요한 API라고 도구에 알리는 헤더 값. 도구가 JWT 모양일 때만 알아본다. */
    private static final String SAMPLE_BEARER = "Bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.sample";

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    private ApiDocs() {}

    /**
     * 요청 하나를 문서화한다. 4xx·5xx면 응답 설명을 공통 오류로 바꾸므로 성공·오류 요청에 같은 것을 붙인다.
     *
     * @param operationId 명세의 operationId. 오류 응답의 예시 이름은 뒤에 상태와 오류 코드가 붙는다
     * @param api 성공했을 때의 설명
     */
    public static ResultHandler api(String operationId, Supplier<ResourceSnippetParametersBuilder> api) {
        return result -> {
            int status = result.getResponse().getStatus();
            String body = result.getResponse().getContentAsString();
            ResourceSnippetParametersBuilder builder = api.get();
            String id = operationId;
            String code = null;
            if (status >= 400) {
                code = JSON.readTree(body).get("code").asString();
                id += "-" + status + "-" + code;
                builder.responseSchema(schema("ErrorResponse"))
                        .responseFields(errorFields())
                        .responseHeaders(List.of());
            }
            ResourceSnippetParameters parameters = builder.build();
            // 도구는 필드를 하나도 적지 않은 본문을 검사하지 않는다.
            assertThat(parameters.getRequestFields().isEmpty())
                    .as("%s: 요청 본문이 있으면 requestFields를 적는다", id)
                    .isEqualTo(result.getRequest().getContentAsByteArray() == null);
            assertThat(parameters.getResponseFields().isEmpty())
                    .as("%s: 응답 본문이 있으면 responseFields를 적는다", id)
                    .isEqualTo(body.isEmpty());

            // 도구는 한 API의 요청 중 하나만 보고 인증 여부를 정한다. 토큰 없이 보낸 401에도 헤더를 넣어 결과를 같게 한다.
            boolean secured = result.getRequest().getHeader(HttpHeaders.AUTHORIZATION) != null
                    || ErrorCode.UNAUTHORIZED.name().equals(code);
            OperationPreprocessor stable = new StableExample(secured);
            document(id, preprocessRequest(stable), preprocessResponse(stable), resource(parameters))
                    .handle(result);
        };
    }

    // ---------- 필드 ----------

    /** 항상 있고 null이 아닌 필드. */
    public static FieldDescriptor field(String path, Object type, String description) {
        return fieldWithPath(path).type(type).description(description);
    }

    /** 값이 정해진 필드. */
    public static FieldDescriptor enumField(String path, Class<? extends Enum<?>> type, String description) {
        return new EnumFields(type).withPath(path).description(description);
    }

    public static FieldDescriptor enumField(String path, List<String> values, String description) {
        return field(path, ENUM, description).attributes(key("enumValues").value(values));
    }

    /** 항상 있지만 null일 수 있는 응답 필드. */
    public static FieldDescriptor nullable(FieldDescriptor field) {
        return constrain(field.optional(), NOT_NULL, Map.of());
    }

    /** 정수. 도구는 최솟값이나 최댓값이 있을 때만 {@code integer}로 적는다. */
    public static FieldDescriptor integer(String path, int min, String description) {
        return constrain(field(path, JsonFieldType.NUMBER, description), MIN, Map.of("value", min));
    }

    public static FieldDescriptor integer(String path, int min, int max, String description) {
        return constrain(integer(path, min, description), MAX, Map.of("value", max));
    }

    /** 빈 문자열이 아니다({@code minLength: 1}). */
    public static FieldDescriptor notBlank(FieldDescriptor field) {
        return constrain(field, NOT_BLANK, Map.of());
    }

    public static FieldDescriptor length(FieldDescriptor field, int min, int max) {
        return constrain(field, LENGTH, Map.of("min", min, "max", max));
    }

    public static FieldDescriptor pattern(FieldDescriptor field, String regexp) {
        return constrain(field, PATTERN, Map.of("regexp", regexp));
    }

    /**
     * 요청 필드. 필수 여부·길이·범위·정규식을 요청 클래스의 Bean Validation 제약에서 읽는다. 필수가 아니면 생략과 null을 모두 허용한다고
     * 적는다.
     *
     * <p>{@code Optional<@Size String>}처럼 안쪽 값에 걸린 제약도 읽는다. 안쪽의 {@code @NotNull}은 생략할 수 있다는 뜻이라 필수로 보지 않는다.
     */
    public static FieldDescriptor requestField(Class<?> request, String name, Object type, String description) {
        FieldDescriptor field = field(name, type, description);
        PropertyDescriptor property = VALIDATOR.getConstraintsForClass(request).getConstraintsForProperty(name);
        List<ConstraintDescriptor<?>> own =
                property == null ? List.of() : List.copyOf(property.getConstraintDescriptors());
        boolean required = own.stream()
                .anyMatch(c -> List.of("NotNull", "NotBlank", "NotEmpty").contains(nameOf(c)));
        if (!required) {
            field.optional();
        }
        boolean notEmpty =
                own.stream().anyMatch(c -> List.of("NotBlank", "NotEmpty").contains(nameOf(c)));
        boolean sized = false;
        Stream<ConstraintDescriptor<?>> inner = property == null
                ? Stream.of()
                : property.getConstrainedContainerElementTypes().stream()
                        .flatMap(element -> element.getConstraintDescriptors().stream());
        for (ConstraintDescriptor<?> constraint :
                Stream.concat(own.stream(), inner).toList()) {
            Map<String, Object> values = constraint.getAttributes();
            switch (nameOf(constraint)) {
                case "Size" -> {
                    sized = true;
                    int min = Math.max((int) values.get("min"), notEmpty ? 1 : 0);
                    constrain(
                            field,
                            type == JsonFieldType.ARRAY ? SIZE : LENGTH,
                            Map.of("min", min, "max", values.get("max")));
                }
                case "Pattern" -> pattern(field, (String) values.get("regexp"));
                case "Min" -> constrain(field, MIN, Map.of("value", values.get("value")));
                case "Max" -> constrain(field, MAX, Map.of("value", values.get("value")));
                default -> {
                    // 옮길 수 없는 제약(@Past, @Email 등)은 description에 적는다.
                }
            }
        }
        if (notEmpty && !sized) {
            notBlank(field);
        }
        return field;
    }

    private static String nameOf(ConstraintDescriptor<?> constraint) {
        return constraint.getAnnotation().annotationType().getSimpleName();
    }

    @SuppressWarnings("unchecked")
    private static FieldDescriptor constrain(FieldDescriptor field, String name, Map<String, Object> configuration) {
        List<Constraint> constraints =
                new ArrayList<>((List<Constraint>) field.getAttributes().getOrDefault(CONSTRAINTS, List.of()));
        constraints.add(new Constraint(name, configuration));
        return field.attributes(key(CONSTRAINTS).value(constraints));
    }

    /** 공통 오류 응답 {@code ErrorResponse}. {@link #api}가 모든 오류 응답에 쓴다. */
    private static List<FieldDescriptor> errorFields() {
        return List.of(
                pattern(
                        field("timestamp", JsonFieldType.STRING, "오류가 난 시각. 오프셋을 포함한 ISO-8601 (Asia/Seoul)"),
                        "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?(Z|[+-]\\d{2}:\\d{2})$"),
                integer("status", 400, 599, "HTTP 상태 코드"),
                enumField("code", ErrorCode.class, "오류 코드. API별로 나오는 값은 응답 예시를 본다"),
                notBlank(field("message", JsonFieldType.STRING, "사용자에게 보여 줄 문구")),
                pattern(field("path", JsonFieldType.STRING, "요청 경로"), "^/"),
                pattern(
                        field("traceId", JsonFieldType.STRING, "요청 추적 ID. 응답 헤더 X-Trace-Id와 같다"),
                        "^[A-Za-z0-9-]{1,64}$"),
                constrain(
                        field("fieldErrors", JsonFieldType.ARRAY, "필드별 검증 오류. INVALID_INPUT일 때만 있을 수 있다")
                                .optional(),
                        SIZE,
                        Map.of("min", 1)),
                notBlank(field("fieldErrors[].field", JsonFieldType.STRING, "검증에 실패한 필드 이름")),
                field("fieldErrors[].message", JsonFieldType.STRING, "사용자에게 보여 줄 문구"));
    }

    /** 예시의 바뀌는 값을 고정하고 키를 정렬한다. {@code charset}이 붙은 JSON도 {@code application/json}으로 맞춘다. */
    private record StableExample(boolean secured) implements OperationPreprocessor {

        @Override
        public OperationRequest preprocess(OperationRequest request) {
            HttpHeaders headers = jsonHeaders(request.getHeaders(), request.getContent());
            if (secured) {
                headers.set(HttpHeaders.AUTHORIZATION, SAMPLE_BEARER);
            }
            OperationRequestFactory factory = new OperationRequestFactory();
            return factory.createFrom(factory.createFrom(request, headers), stableJson(request.getContent()));
        }

        @Override
        public OperationResponse preprocess(OperationResponse response) {
            HttpHeaders headers = jsonHeaders(response.getHeaders(), response.getContent());
            OperationResponseFactory factory = new OperationResponseFactory();
            return factory.createFrom(factory.createFrom(response, headers), stableJson(response.getContent()));
        }

        private static HttpHeaders jsonHeaders(HttpHeaders original, byte[] content) {
            HttpHeaders headers = new HttpHeaders();
            headers.addAll(original);
            if (content.length > 0) {
                headers.setContentType(MediaType.APPLICATION_JSON);
            }
            return headers;
        }

        private static byte[] stableJson(byte[] content) {
            return content.length == 0
                    ? content
                    : JSON.writeValueAsBytes(stable(JSON.readValue(content, Object.class)));
        }

        /** 타입이 같을 때만 바꾼다. 다르면 그대로 두어 REST Docs의 타입 검사에 걸리게 한다. */
        private static Object stable(Object value) {
            if (value instanceof List<?> list) {
                return list.stream().map(StableExample::stable).toList();
            }
            if (value instanceof Map<?, ?> map) {
                Map<Object, Object> copy = new LinkedHashMap<>();
                map.forEach((name, child) -> {
                    Object fixed = FIXED_VALUES.get(name);
                    boolean sameType = fixed != null && child != null && fixed.getClass() == child.getClass();
                    copy.put(name, sameType ? fixed : stable(child));
                });
                return copy;
            }
            return value;
        }
    }
}
