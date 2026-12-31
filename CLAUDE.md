# CLAUDE.md

AI 면접 시스템의 계정 서비스 레포지토리. 멀티레포 구성·의존 관계는 워크스페이스 `CLAUDE.md` 참고.

## 맡은 것

- 로그인·회원·관리자 회원 관리 요청을 받는다. 계정 데이터, JWT 개인키, `user.withdrawn` 토픽의 주인은 이 서비스 하나다. backend(면접)와 notification은 이 서비스의 JWKS로 토큰을 확인한다.
- **탈퇴 소식 발행은 켜 둔다**(`WITHDRAWAL_PUBLISH_ENABLED`, 기본 `true`). 꺼져 있으면 탈퇴한 회원의 면접이 지워지지 않는다. 장애 때 잠깐 멈추는 용도로만 끈다. 꺼도 탈퇴는 되고 소식은 `user_withdrawn_outbox`에 쌓이며, 다시 켜면 쌓인 것부터 모두 나간다.

## 기술 스택

- Java 25, Spring Boot 4.2, Gradle 9 (Wrapper 사용)
- Spring Web MVC, Data JPA, Validation, Actuator, Lombok, Jackson 3 (`tools.jackson.*`)
- Spring Security 7: JWT 발급·검증(RS256, 공개키는 `GET /.well-known/jwks.json`), OAuth2 Client(Google)
- PostgreSQL(이 서비스 전용 DB), Flyway
- Kafka(Spring Kafka): `user.withdrawn` 발행만 한다. Consumer는 없다.
- 이메일(Spring Mail): 가입·계정 찾기 인증 코드

## 검증 명령

커밋·PR 전에 돌린다.

```bash
./gradlew build          # 빌드 + spotlessCheck(포맷 검사) + 테스트. PR 전 필수
./gradlew spotlessCheck  # 포맷 검사만 (Java 변경이 없을 때 등)
./gradlew spotlessApply  # 포맷 고치기
./gradlew test --tests '*ClassName*'   # 단일 테스트
./gradlew updateOpenApi  # API를 바꿨을 때. 전체 테스트로 docs/openapi.json을 갱신한다
./gradlew openApiTest    # 빠진 API·실제 응답이 명세에 맞는지 확인. build에 들어 있다
```

- 테스트에는 Docker와 이웃 폴더 `../ai-interview-backend`(계약 폴더 `src/test/resources/contracts`)가 필요하다. 계약 폴더가 다른 곳에 있으면 환경변수 `CONTRACTS_DIR`로 알려 준다. 폴더가 없으면 테스트가 실패한다.
  - 통합 테스트는 `@IntegrationTest`(`support` 패키지)를 붙인다. Testcontainers(`pgvector/pgvector:pg17`·`apache/kafka:3.8.0`) + MockMvc + `test` 프로필이 적용되고, 같은 설정의 테스트끼리 컨텍스트를 재사용한다.
  - `@IntegrationTest`는 주기 작업을 끈다(`app.scheduling.enabled=false`). 탈퇴 소식을 실제로 Kafka에 보내야 하는 테스트만 `@WithdrawalPipelineTest`로 주기 작업을 켠다. 발행 스위치는 기본값이 켜짐이라, 주기 작업을 켜는 테스트는 모두 소식을 보낸다.
  - JWT 서명 키는 테스트 JVM마다 새로 만든다(`support/JwtTestKeys`). 테스트용 개인키를 커밋하지 않는다.
  - 테스트 데이터는 공유 DB에 남으므로 아이디·이메일은 UUID로 매번 다르게 만든다. Kafka 메시지는 키(userId)로 걸러서 본다(`support/KafkaTestRecords`).

### CI (GitHub Actions)

- `.github/workflows/ci.yml`: `develop` 대상 PR과 `develop` push마다 `./gradlew build`를 돌린다. 계약은 backend `develop`에서 받는다. 실패하면 `build/reports/tests`를 artifact `test-reports`로 올린다.
- 체크 이름은 `test`이고 `develop` 브랜치 보호의 필수 체크다. 워크플로에 `paths` 필터를 걸지 않고, job 이름을 바꾸면 브랜치 보호의 필수 체크 이름도 같이 바꾼다.
- `develop` push에서는 `test` 통과 뒤 `image` job이 `ghcr.io/dkfxnqlxmrkt/ai-interview-account`에 `develop-<git sha>`·`develop` 태그로 올린다(PR에서는 건너뜀).

## 로컬 실행

```bash
./gradlew bootRun --args='--spring.profiles.active=local'   # http://localhost:8080
```

- `ai-interview-infra` compose의 PostgreSQL(`localhost:5432`)이 필요하다. Kafka(`localhost:9092`)와 Mailpit(`localhost:1025`)은 없어도 뜬다. Mailpit이 없으면 인증 코드 메일을 보내지 못해 일반 가입이 `503`이다.
- 비밀값은 `../ai-interview-infra/.env`에서 읽는다. `DB_NAME`·`DB_USER`는 면접 DB이므로 DB 키만 이름이 다르다.
  - `ACCOUNT_DB_NAME`·`ACCOUNT_DB_USER`(기본 `ai_interview_account`), `ACCOUNT_DB_PASSWORD`(없으면 `DB_PASSWORD`). `ACCOUNT_DB_PASSWORD=`처럼 빈 값으로 두면 빈 비밀번호로 접속한다.
  - `JWT_PRIVATE_KEY`(필수. 없으면 기동에 실패한다), `JWT_ADDITIONAL_PUBLIC_KEYS`(선택)
- Google에 등록한 콜백 주소가 `localhost:8080`이라 포트를 바꾸면 Google 로그인이 되지 않는다. backend(면접)는 8083을 쓴다.
- 환경변수 전체는 `docs/docker.md`에 있다.

## 프로젝트 구조

- 기본 패키지: `com.aiinterview.account`
- 기능별 패키지: `{feature}/api`(컨트롤러·요청/응답), `{feature}/application`(서비스), `{feature}/domain`(엔티티·리포지토리)
  - `auth`: 가입, 로그인, 토큰, Google 로그인, 인증 메일, 계정 찾기, JWKS, 탈퇴. `user`: 프로필, 연락처 내부 API, 탈퇴 아웃박스. `admin`: 관리자 회원 관리
  - `global/error`: `ErrorCode` + `BusinessException`을 던지면 `GlobalExceptionHandler`가 공통 에러 응답으로 변환
  - `global/kafka`: 토픽 선언, 공통 본문(`EventEnvelope`), 브로커 확인까지 기다리는 `KafkaAckSender`
  - `global/trace`·`global/logging`·`global/security`·`global/config`: `X-Trace-Id`, JSON 로그, Security·CORS, 스케줄링·`@Async`
- DB 마이그레이션: `src/main/resources/db/migration/V{n}__{설명}.sql`

## 개발 규칙

### DB / JPA

- 스키마 변경은 새 Flyway 마이그레이션 파일로 추가한다. 이미 적용된 `V*.sql`은 수정하지 않는다.
- `ddl-auto: validate`이므로 엔티티와 스키마가 일치해야 한다. `open-in-view: false`라 지연 로딩은 서비스 트랜잭션 안에서 처리한다.
- backend DB에 접속하지 않는다.

### Kafka

- 탈퇴 소식은 회원 삭제와 같은 트랜잭션에서 `user_withdrawn_outbox`에 저장하고(`WithdrawalOutbox`), 1초 주기 작업이 브로커 확인을 받은 행만 지운다. 요청 스레드에서 직접 발행하지 않는다.
- 토픽은 `user.withdrawn` 하나만 선언한다. 나머지는 `.retry`·`.dlq`를 포함해 backend가 선언한다. `user.withdrawn`은 이 서비스만 선언한다(파티션 3, 복제 1, `retention.ms=-1`). 기동할 때 실패하면 주기 발행이 성공할 때까지 다시 선언하고, 그 전에는 소식을 보내지 않는다.
- Kafka가 없거나 멈춰도 앱이 뜨고 로그인·탈퇴가 되어야 한다.

### Pod는 1개

Google 로그인 도중의 정보를 서버 메모리(HTTP 세션)에 두므로 Pod를 늘리면 로그인이 실패할 수 있다.

### 계약

- 새 API와 오류 응답은 통합 테스트에 문서화를 붙여 OpenAPI 명세(`docs/openapi.json`)에 넣는다. 빠뜨리거나 갱신하지 않으면 `build`가 실패한다. 방법은 `docs/openapi.md`에 있다.
- 화면을 깨뜨리는 명세 변경은 PR의 CI가 막는다. 의도한 변경이라도 `.github/openapi/allowed-changes.txt`에 스스로 적지 말고 조율자에게 먼저 묻는다.
- REST 응답·`user.withdrawn`·연락처 응답의 원본은 backend `src/test/resources/contracts/`다. 이 레포에 복사하지 않는다.
- 바꿔야 하면 Confluence 문서 → backend → 이 레포 순서로 한다.

### 보안

- 비밀값은 커밋하지 않고 `${ENV_VAR}` 형태로 주입한다. 공개 레포다.
- `.env`, `application-secret*.yml` 등 민감 파일을 읽거나 커밋하지 않는다.
- 이메일·이름을 로그에 남기지 않는다. `/internal/**`은 인증이 없으므로 Ingress에 열지 않는다.

## Git 워크플로

Git 규칙은 아래 문서를 따른다. (규칙 원본은 Confluence, 레포 내 요약은 CONTRIBUTING.md — 이 파일에 중복 작성하지 않는다.)

@CONTRIBUTING.md

Claude Code 작업 시 추가 사항:

- 커밋은 `git commit -m`/`-F`로 작성하므로 `.gitmessage.txt` 템플릿이 적용되지 않는다. 위 Commit Convention의 body/footer 형식을 직접 따른다.
- 작업 사이클: `/aic:start AIS-n` → 구현 → `/aic:commit` → `/aic:pr` → `/aic:finish` (공통 플러그인 `aic`)
- Java 파일을 수정하면 PostToolUse 훅이 해당 파일을 Spotless로 자동 포맷한다. 따로 포맷하지 않아도 되며, 훅이 포맷 실패를 보고하면 대부분 문법 오류이므로 해당 위치를 고친다.
- 훅이 파일을 다시 쓰므로, 같은 파일을 이어서 수정할 때는 최신 내용을 다시 읽고 수정한다.

## 커밋 규칙

- 스테이징 제외: `.env*`(`.env.example` 제외), `application-secret*.yml`, `build/`, `.gradle/`
- 같은 커밋에 둘 것: Flyway 마이그레이션과 그것을 쓰는 엔티티 변경
- scope: 기능 패키지명(`auth`, `user`, `admin`) 또는 영역(`db`, `kafka`, `security`, `claude`, `config`)

## PR 확인 사항

- 리뷰어 주의 항목(`.claude/aic.json`의 `reviewFlags`)에 걸리면 본문 "주요 변경 사항"에 적는다.
  - DB 마이그레이션: 새 파일명과 스키마 변경 요약
  - 설정 파일: 새 환경변수와 기본값, 로컬·운영에 필요한 값. `docs/docker.md` 표도 고친다.
  - API 계층·에러 코드: 계약과의 호환성 (호환되지 않으면 `BREAKING CHANGE`와 허용 항목의 이유), 명세 갱신 여부
  - 탈퇴 소식 발행: 토픽 설정(파티션 3, 복제 1, `retention.ms=-1`)이 그대로인지, 발행 스위치 기본값이 켜짐인지
  - 보안 설정·빌드 의존성: 바뀐 인증·인가·CORS 규칙, 추가·변경한 의존성
- Docker가 실행 중이 아니어서 테스트를 못 돌렸으면 그 사실을 그대로 적는다. 결과를 추측해 적지 않는다.
- 병합 전 `gh pr checks`로 CI 체크 `test` 통과를 확인한다.
- 테스트 항목 형식: "`./gradlew build` 통과 (테스트 n개)". 일부만 돌렸으면 실제로 돌린 명령을 적는다.

## graphify

함수·메서드의 **호출부를 찾을 때** `graphify callers NAME`을 쓴다. 그 밖의 탐색은 grep·파일 읽기를 그대로 쓴다.

- `ambiguous`가 나오면 `Class.method`나 `FILE:NAME`으로 다시 조회한다. 출력에 `rg cross-check skipped`가 있으면 grep으로 다시 확인한다.
- 조회하기 전에 그래프가 없거나(새 worktree 등) 코드가 바뀌었으면 `graphify update .`를 실행한다(AST만, API 비용 없음).
- `graphify-out/`은 커밋하지 않는다(`.gitignore`).
