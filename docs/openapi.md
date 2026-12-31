# OpenAPI 명세

통합 테스트의 요청·응답으로 `docs/openapi.json`을 만든다. Spring REST Docs와 `restdocs-api-spec`을 쓴다. 이 파일은 손으로 고치지 않고 아래 명령으로 갱신해 같이 커밋한다.

```bash
./gradlew updateOpenApi   # 전체 테스트를 돌리고 docs/openapi.json을 갱신한다
```

`./gradlew build`와 CI는 다음을 확인한다.

| 태스크 | 실패하는 경우 |
| --- | --- |
| `openApiTest` | 서버의 API가 명세에 없다. 실제 응답이 명세에 맞지 않는다 |
| `checkOpenApi` | `docs/openapi.json`이 테스트로 만든 명세와 다르다(바이트 단위) |
| CI의 호환성 비교 | `develop`의 명세와 비교해 화면을 깨뜨리는 변경이 있다 |

`--tests`로 일부 테스트만 돌리면 명세도 일부만 만들어진다. 명세는 위 명령으로 만든다.

## 새 API를 만들 때

1. 기능 패키지의 `*ApiDocs`에 설명을 한 번 적는다. 예: `user/UserApiDocs`
2. 통합 테스트의 요청에 붙인다. 성공과 오류에 같은 것을 붙인다.

   ```java
   mockMvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized()).andDo(UserApiDocs.getMe());
   ```

- 성공 응답과, 그 API에서 나는 오류 코드마다 한 번씩 붙인다. 테스트가 받은 응답인데 붙이지 않았으면 `openApiTest`가 실패한다. **테스트가 아예 없는 오류는 찾지 못하므로** 코드를 보고 테스트를 만든다.
- 이름은 성공이면 `operationId`, 오류면 `operationId-상태-오류코드`다. 같은 이름으로 다른 예시를 남기면 테스트가 실패한다. 실행 순서에 따라 명세가 달라지기 때문이다. 한 요청에만 붙인다.
- 배열은 원소의 필드(`items[].name`)까지 적고, 원소가 있는 응답에 붙인다.
- 같은 스키마 이름에는 같은 필드 목록을 쓴다. 다르면 하나만 남는다.
- 필수 필드가 빠진 요청에는 붙일 수 없다. 400 예시는 빈 값이나 틀린 형식으로 만든다.
- 실행할 때마다 달라지는 값, 토큰·코드·키가 새로 생기면 `ApiDocs.FIXED_VALUES`에 가짜 값을 넣는다. 공개 레포이므로 실제 값이 예시에 남으면 안 된다.

필드는 `support/ApiDocs`의 메서드로 적는다.

| 상황 | 쓰는 것 |
| --- | --- |
| 요청 필드 | `requestField(요청 클래스, …)`. 필수 여부·길이·범위·정규식을 Bean Validation 제약에서 읽는다 |
| 항상 있는 응답 필드 | `field` |
| 항상 있지만 null일 수 있는 응답 필드 | `nullable(field(…))` |
| 정수 | `integer(이름, 최솟값, …)`. 범위가 없으면 `number`로 나온다 |
| 정해진 값, 날짜 | `enumField`, 타입 `DATE` |
| 길이, 정규식 | `length`, `notBlank`, `pattern` |
| 문자열 배열 | `stringArray` |
| 경로 변수, 정수 쿼리 | `pathParameters(pathId(…))`, `queryParameters(integerQuery(…))` |
| 응답 헤더 | `responseHeaders(headerWithName(…))`. 오류 응답의 `Retry-After`는 자동으로 들어간다 |
| Refresh Token 쿠키 | `AuthApiDocs.refreshTokenCookie()`처럼 `requestHeaders`에 적는다. `build.gradle`이 `in: cookie`로 바꾼다 |

공통 오류(`ErrorResponse`)의 필드는 `ApiDocs`에만 있다. 상태가 4xx·5xx면 자동으로 쓰므로 따로 적지 않는다.

## `openApiTest`가 실패하면

| 메시지 | 할 일 |
| --- | --- |
| 명세에 성공 응답이 없는 API | 위 방법으로 문서화한다 |
| 명세에 없는 상태, 명세에 없는 오류 코드 | 그 응답을 받은 테스트에 문서화를 붙인다 |
| `/필드: …`(enum·pattern·길이·범위·필수 등) | 서버가 틀렸으면 서버를, 설명이 틀렸으면 `*ApiDocs`를 고친다 |
| 요청 본문이 필수인 API | `build.gradle`의 `openapi3` 후처리를 고친다. 지금은 요청 본문을 모두 필수로 적는다 |

실제 응답 검사는 `@IntegrationTest`의 MockMvc가 받은 응답을 모두 대상으로 한다. 따로 붙일 것은 없다. 저장한 파일이 아니라 방금 만든 명세로 검사하므로, 필드를 추가할 때는 코드·테스트·`*ApiDocs`를 고치고 `updateOpenApi`를 한 번 돌리면 된다.

## 호환성 비교

`develop` 대상 PR의 CI가 `test` 체크 안에서 `.github/openapi/check-compat.sh`로 비교한다. 도구는 oasdiff(버전·체크섬 고정)다. 커밋한 뒤 PC에서도 돌릴 수 있다(Linux amd64).

```bash
.github/openapi/check-compat.sh origin/develop
```

- `WARN` 이상이면 실패한다. oasdiff가 참고로만 보는 선택 응답 필드 삭제, 오류 상태 삭제, 응답 헤더 삭제, 응답 enum 값 삭제는 `severity-levels.txt`에서 오류로 올렸다.
- 오류 코드(`ErrorResponse.code`)는 추가만 통과한다. 화면이 코드에 따라 동작을 나누므로 삭제와 이름 변경은 실패한다. 다른 응답 enum은 값 추가도 실패한다.
- 특정 API가 어떤 오류 코드를 더는 내지 않는 변경은 찾지 못한다. 코드별 응답은 명세의 예시에만 있기 때문이다.

### 의도한 변경 통과시키기

1. **워커는 스스로 허용 항목을 추가하지 않는다. 조율자에게 무엇이 왜 깨지는지 알리고 묻는다.** 화면을 먼저 고쳐야 하는지도 이때 정한다.
2. 허락을 받으면 비교 단계가 출력한 문장을 `.github/openapi/allowed-changes.txt`에 `in API`부터 `]`까지 그대로 옮기고, 같은 줄 뒤에 이유와 이슈 번호를 적는다. API·상태마다 한 줄이다. 오류 코드를 지우면 모든 오류 응답에서 한 줄씩 나온다.
3. PR 본문에도 적는다.

병합된 줄은 효력이 없다. 비교는 그 PR에서 새로 적은 줄만 허용한다. 그래서 낡은 줄이 나중의 같은 변경을 통과시키지 않는다. 낡은 줄은 다음에 이 파일을 고치는 PR에서 지운다.

## 명세에 옮길 수 없는 규칙

| 규칙 | 처리 |
| --- | --- |
| `additionalProperties: false` | 명세에는 없다. 적지 않은 응답 필드가 있으면 REST Docs가 테스트를 실패시킨다 |
| `format: date-time`, `email` | `pattern`이나 설명으로 적는다 |
| 생략할 수 있지만 null은 안 되는 필드 | 도구가 null 허용으로 적는다. `build.gradle`의 `openapi3`에서 고친다(`UpdateMeRequest.name`) |
| null 허용 enum의 `null` 값 | 도구가 받지 않는다. `build.gradle`의 `openapi3`가 자동으로 더한다 |
| 문자열 배열 원소의 길이·정규식 | 설명으로 적는다(`LoginIdResponse.oauthProviders`) |
| `Set-Cookie`의 속성 | 설명으로 적는다 |
| 인증이 없는 내부 API | `security`가 없다. 클러스터 안에서만 부른다는 것은 설명으로 적는다 |
| `if`/`then`, `@Past` 등 | 설명으로 적는다 |

REST Docs는 필드의 유무와 기본 타입만 검사한다. 값의 형식과 `nullable` 필드의 누락은 `OpenApiResponseTest`가 검사한다. backend 계약 테스트(`Contracts`)는 AIS-117에서 정리할 때까지 그대로 둔다.
