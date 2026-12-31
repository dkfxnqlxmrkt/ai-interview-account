package com.aiinterview.account.support;

import static com.epages.restdocs.apispec.ResourceDocumentation.headerWithName;
import static com.epages.restdocs.apispec.ResourceDocumentation.parameterWithName;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static com.epages.restdocs.apispec.Schema.schema;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest;
import static org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.snippet.Attributes.key;

import com.aiinterview.account.global.error.ErrorCode;
import com.epages.restdocs.apispec.EnumFields;
import com.epages.restdocs.apispec.ParameterDescriptorWithType;
import com.epages.restdocs.apispec.ResourceSnippetParameters;
import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import com.epages.restdocs.apispec.SimpleType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.metadata.ConstraintDescriptor;
import jakarta.validation.metadata.PropertyDescriptor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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
import org.springframework.restdocs.snippet.AbstractDescriptor;
import org.springframework.test.web.servlet.ResultHandler;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** 통합 테스트의 요청·응답을 OpenAPI 명세로 남긴다. 작성 규칙은 {@code docs/openapi.md}에 있다. */
public final class ApiDocs {

    /** 도구가 형식({@code format: date}, {@code enum})을 적게 하는 필드 타입. {@link JsonFieldType}에는 없다. */
    public static final String DATE = "date";

    /** 오프셋 없는 ISO-8601 날짜·시각({@code LocalDateTime}). */
    public static final String LOCAL_DATE_TIME = "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?$";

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
    private static final Map<String, Object> FIXED_VALUES = Map.ofEntries(
            Map.entry("userId", 1),
            Map.entry("loginId", "user_1234"),
            Map.entry("email", "user@example.com"),
            Map.entry("phoneNumber", "010-1234-5678"),
            Map.entry("createdAt", "2026-01-01T09:00:00"),
            Map.entry("connectedAt", "2026-01-01T09:00:00"),
            Map.entry("lockedAt", "2026-01-01T09:00:00"),
            Map.entry("timestamp", "2026-01-01T09:00:00+09:00"),
            Map.entry("traceId", "0123456789abcdef"),
            Map.entry("totalElements", 1),
            Map.entry("totalPages", 1),
            Map.entry("accessToken", "example-access-token"),
            Map.entry("linkToken", "example-link-token"),
            Map.entry("kid", "example-key-id"),
            Map.entry("n", "example-modulus"));

    /** 이름별로 남긴 예시. 같은 이름에 다른 예시를 남기면 테스트 실행 순서에 따라 명세가 달라지므로 막는다. */
    private static final Map<String, String> EXAMPLES = new ConcurrentHashMap<>();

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
                        .responseHeaders(
                                result.getResponse().containsHeader(HttpHeaders.RETRY_AFTER)
                                        ? List.of(constrain(
                                                headerWithName(HttpHeaders.RETRY_AFTER)
                                                        .type(SimpleType.INTEGER)
                                                        .description("다시 요청할 수 있을 때까지 남은 초"),
                                                MIN,
                                                Map.of("value", 1)))
                                        : List.of());
            }
            ResourceSnippetParameters parameters = builder.build();
            // 도구는 필드를 하나도 적지 않은 본문을 검사하지 않는다.
            byte[] request = result.getRequest().getContentAsByteArray();
            assertThat(parameters.getRequestFields().isEmpty())
                    .as("%s: 요청 본문이 있으면 requestFields를 적는다", id)
                    .isEqualTo(request == null);
            assertThat(parameters.getResponseFields().isEmpty())
                    .as("%s: 응답 본문이 있으면 responseFields를 적는다", id)
                    .isEqualTo(body.isEmpty());

            String example = (request == null ? "" : new String(StableExample.stableJson(request, true), UTF_8))
                    + new String(StableExample.stableJson(body.getBytes(UTF_8), false), UTF_8);
            assertThat(example)
                    .as("%s: 같은 이름의 예시가 서로 다르다. 문서화는 한 요청에만 붙이거나, 바뀌는 값을 FIXED_VALUES에 넣는다", id)
                    .isEqualTo(EXAMPLES.computeIfAbsent(id, name -> example));

            // 도구는 한 API의 요청 중 하나만 보고 인증 여부를 정한다. 토큰 없이 보낸 401에도 헤더를 넣어 결과를 같게 한다.
            boolean secured = result.getRequest().getHeader(HttpHeaders.AUTHORIZATION) != null
                    || ErrorCode.UNAUTHORIZED.name().equals(code);
            OperationPreprocessor stable = new StableExample(secured);
            document(id, preprocessRequest(stable), preprocessResponse(stable), resource(parameters))
                    .handle(result);
        };
    }

    // ---------- 매개변수 ----------

    /** 경로 변수로 받는 번호. */
    public static ParameterDescriptorWithType pathId(String name, String description) {
        return parameterWithName(name).type(SimpleType.INTEGER).description(description);
    }

    /** 생략할 수 있는 정수 쿼리. */
    public static ParameterDescriptorWithType integerQuery(
            String name, int defaultValue, int min, int max, String description) {
        ParameterDescriptorWithType query = parameterWithName(name)
                .type(SimpleType.INTEGER)
                .defaultValue(defaultValue)
                .optional()
                .description(description);
        return constrain(constrain(query, MIN, Map.of("value", min)), MAX, Map.of("value", max));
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

    /** 문자열 배열. 원소의 길이나 정규식은 도구가 받지 않으므로 설명에 적는다. */
    public static FieldDescriptor stringArray(String path, String description) {
        return field(path, JsonFieldType.ARRAY, description)
                .attributes(key("itemsType").value("string"));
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
    private static <T extends AbstractDescriptor<T>> T constrain(
            T field, String name, Map<String, Object> configuration) {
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
            return factory.createFrom(factory.createFrom(request, headers), stableJson(request.getContent(), true));
        }

        @Override
        public OperationResponse preprocess(OperationResponse response) {
            HttpHeaders headers = jsonHeaders(response.getHeaders(), response.getContent());
            OperationResponseFactory factory = new OperationResponseFactory();
            return factory.createFrom(factory.createFrom(response, headers), stableJson(response.getContent(), false));
        }

        private static HttpHeaders jsonHeaders(HttpHeaders original, byte[] content) {
            HttpHeaders headers = new HttpHeaders();
            headers.addAll(original);
            if (content.length > 0) {
                headers.setContentType(MediaType.APPLICATION_JSON);
            }
            return headers;
        }

        private static byte[] stableJson(byte[] content, boolean request) {
            return content.length == 0
                    ? content
                    : JSON.writeValueAsBytes(stable(JSON.readValue(content, Object.class), request));
        }

        /** 타입이 같을 때만 바꾼다. 다르면 그대로 두어 REST Docs의 타입 검사에 걸리게 한다. */
        private static Object stable(Object value, boolean request) {
            if (value instanceof List<?> list) {
                return list.stream().map(child -> stable(child, request)).toList();
            }
            if (value instanceof Map<?, ?> map) {
                Map<Object, Object> copy = new LinkedHashMap<>();
                map.forEach((name, child) -> {
                    if ("fieldErrors".equals(name) && child instanceof List<?> errors) {
                        // 검증기가 돌려주는 순서는 실행할 때마다 다르다.
                        copy.put(
                                name,
                                errors.stream()
                                        .sorted(Comparator.comparing(Object::toString))
                                        .toList());
                        return;
                    }
                    Object fixed = FIXED_VALUES.get(name);
                    if (child instanceof String text) {
                        if (request && "code".equals(name)) {
                            fixed = stableCode(text);
                        } else if (!request && "path".equals(name)) {
                            // 경로 변수의 번호
                            fixed = text.replaceAll("/\\d+", "/1");
                        }
                    }
                    boolean sameType = fixed != null && child != null && fixed.getClass() == child.getClass();
                    copy.put(name, sameType ? fixed : stable(child, request));
                });
                return copy;
            }
            return value;
        }

        /** 요청의 {@code code}는 메일 인증 코드(숫자 6자리)이거나 Google 로그인 코드다. 응답의 {@code code}는 오류 코드라 그대로 둔다. */
        private static String stableCode(String code) {
            if (code.matches("\\d{6}")) {
                return "123456";
            }
            return code.length() > 20 ? "example-authorization-code" : code;
        }
    }
}
