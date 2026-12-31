# OpenAPI 명세

통합 테스트가 통과하면 그 요청·응답으로 `build/api-spec/openapi.json`을 만든다. Spring REST Docs와 `restdocs-api-spec`을 쓴다. 파일은 커밋하지 않는다.

```bash
./gradlew openapi3      # 전체 테스트를 돌리고 명세를 만든다
./gradlew openApiTest   # 위에 더해, 서버의 API가 명세에 모두 있는지 확인한다. build에 들어 있다
```

`--tests`로 일부 테스트만 돌리면 조각도 일부만 남는다. 명세는 위 명령으로 만든다.

## 새 API를 만들 때

1. 기능 패키지의 `*ApiDocs`에 설명을 한 번 적는다. 예: `user/UserApiDocs`
2. 통합 테스트의 요청에 붙인다. 성공과 오류에 같은 것을 붙인다.

   ```java
   mockMvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized()).andDo(UserApiDocs.getMe());
   ```

- 성공 응답과, 그 API에서 나는 오류 코드마다 한 번씩 붙인다. **붙이지 않은 오류 응답은 경고 없이 명세에서 빠진다.**
- 이름은 성공이면 `operationId`, 오류면 `operationId-상태-오류코드`다. 이름이 같으면 나중 것이 앞의 것을 덮어쓴다.
- 배열은 원소의 필드(`items[].name`)까지 적고, 원소가 있는 응답에 붙인다.
- 같은 스키마 이름에는 같은 필드 목록을 쓴다. 다르면 하나만 남는다.
- 실행할 때마다 달라지는 값이 새로 생기면 `ApiDocs.FIXED_VALUES`에 넣는다.

필드는 `support/ApiDocs`의 메서드로 적는다.

| 상황 | 쓰는 것 |
| --- | --- |
| 요청 필드 | `requestField(요청 클래스, …)`. 필수 여부·길이·범위·정규식을 Bean Validation 제약에서 읽는다 |
| 항상 있는 응답 필드 | `field` |
| 항상 있지만 null일 수 있는 응답 필드 | `nullable(field(…))` |
| 정수 | `integer(이름, 최솟값, …)`. 범위가 없으면 `number`로 나온다 |
| 정해진 값, 날짜 | `enumField`, 타입 `DATE` |
| 길이, 정규식 | `length`, `notBlank`, `pattern` |

공통 오류(`ErrorResponse`)의 필드는 `ApiDocs`에만 있다. 상태가 4xx·5xx면 자동으로 쓰므로 따로 적지 않는다.

## `OpenApiCoverageTest`가 실패하면

| 메시지 | 할 일 |
| --- | --- |
| 명세에 성공 응답이 없는 API | 위 방법으로 문서화한다. 예외 목록에 넣지 않는다 |
| 이미 문서화한 API, 서버에 없는 API | `NOT_DOCUMENTED_YET`에서 지운다 |

`NOT_DOCUMENTED_YET`에는 AIS-112에서 문서화할 API만 있다.

## 명세에 옮길 수 없는 규칙

| 규칙 | 처리 |
| --- | --- |
| `additionalProperties: false` | 명세에는 없다. 적지 않은 응답 필드가 있으면 REST Docs가 테스트를 실패시킨다 |
| `format: date-time`, `email` | `pattern`이나 설명으로 적는다 |
| 생략할 수 있지만 null은 안 되는 필드 | 도구가 null 허용으로 적는다. `build.gradle`의 `openapi3`에서 고친다(`UpdateMeRequest.name`) |
| null 허용 enum의 `null` 값 | 도구가 받지 않는다. `build.gradle`의 `openapi3`가 자동으로 더한다 |
| 요청 본문 필수(`requestBody.required`) | 도구가 적지 않아 선택으로 나온다. 실제로는 본문이 필요하다 |
| `if`/`then`, `@Past` 등 | 설명으로 적는다 |

REST Docs는 필드의 유무와 기본 타입만 검사한다. 응답 값이 `pattern`·길이·범위·enum·날짜 형식에 맞는지와 `nullable` 필드가 통째로 빠졌는지는 backend 계약 테스트(`Contracts`)가 확인한다.
