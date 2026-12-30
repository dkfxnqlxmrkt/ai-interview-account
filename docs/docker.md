# 컨테이너 이미지 빌드·실행

`Dockerfile`(레포 루트)로 계정 서비스 이미지를 만든다. 구성은 backend와 같다: `eclipse-temurin:25-jdk`에서 `bootJar`를 만들어 레이어로 풀고, `eclipse-temurin:25-jre`에서 비루트 `app`(uid 10001)으로 실행한다. 컨테이너 포트는 8080이다.

- 이미지 빌드에서는 테스트를 돌리지 않는다. 테스트는 `./gradlew build`에서 돌린다.
- `.dockerignore`는 허용 목록이다. `.env*`·`build/`·`.git`·`src/test/`는 빌드 컨텍스트에 들어가지 않는다.
- 프로필 없이 실행한다. 로그는 JSON(설계 문서 4-2 형식)이다. `local` 프로필은 `localhost` 고정이라 컨테이너에서 쓰지 않는다.

```bash
docker build -t ai-interview-account:local .
```

`develop`에 병합하면 CI의 `image` job이 `ghcr.io/dkfxnqlxmrkt/ai-interview-account`에 `develop`·`develop-<git sha>` 태그로 올린다.

## 환경변수

`DB_*`는 이 서비스 전용 DB의 값이다. backend(면접 DB)의 값을 넣지 않는다. JWT 개인키는 이 서비스만 갖는다.

| 이름 | 뜻 | 필수 | 기본값 | 비밀 |
| --- | --- | --- | --- | --- |
| `DB_HOST` | PostgreSQL 주소 | | `localhost` | |
| `DB_PORT` | PostgreSQL 포트 | | `5432` | |
| `DB_NAME` | 이 서비스 전용 DB | | `ai_interview_account` | |
| `DB_USER` | 전용 DB의 소유자 계정 | | `ai_interview_account` | |
| `DB_PASSWORD` | 위 계정의 비밀번호 | ✓ | | ✓ |
| `KAFKA_BOOTSTRAP_SERVERS` | 브로커 주소 | ✓ | | |
| `WITHDRAWAL_PUBLISH_ENABLED` | 탈퇴 소식(`user.withdrawn`)을 Kafka로 보낼지. 장애 때 잠깐 멈추는 용도로만 끈다. **꺼져 있는 동안에는 탈퇴한 회원의 면접이 지워지지 않는다.** 소식은 `user_withdrawn_outbox`에 쌓이고, 켜면 쌓인 것부터 모두 나간다 | | `true` | |
| `JWT_PRIVATE_KEY` | Access Token 서명 개인키(RS256). RSA 2048비트 이상, PKCS#8 DER의 Base64 한 줄. | ✓ | | ✓ |
| `JWT_ADDITIONAL_PUBLIC_KEYS` | 키 교체 때 함께 받는 공개키. X.509 SubjectPublicKeyInfo DER의 Base64, 쉼표로 구분 | | (빈 값) | |
| `GOOGLE_CLIENT_ID` | Google OAuth2 | ✓ | | |
| `GOOGLE_CLIENT_SECRET` | Google OAuth2 | ✓ | | ✓ |
| `OAUTH2_REDIRECT_URI` | Google 로그인 후 돌아갈 프론트엔드 주소 | ✓ | | |
| `CORS_ALLOWED_ORIGINS` | 프론트엔드 Origin. 쉼표로 구분 | ✓ | | |
| `AUTH_COOKIE_SECURE` | Refresh Token 쿠키의 `Secure` 속성. 로컬 http에서는 `false` | | `true` | |
| `MAIL_HOST` | SMTP 주소. 인증 코드 메일에 쓴다 | | `localhost` | |
| `MAIL_PORT` | SMTP 포트 | | `1025` | |
| `MAIL_USERNAME` | SMTP 계정. 있을 때만 인증한다 | | (빈 값) | ✓ |
| `MAIL_PASSWORD` | SMTP 비밀번호 | | (빈 값) | ✓ |
| `MAIL_FROM` | 보내는 사람 주소 | | `no-reply@ai-interview.localhost` | |
| `SERVER_PORT` | HTTP 포트 | | `8080` | |
| `JAVA_TOOL_OPTIONS` | JVM 옵션. 바꾸면 기본값을 통째로 덮어쓴다 | | `-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError` | |

`local` 프로필은 infra `.env`를 읽는다. `.env`의 `DB_NAME`·`DB_USER`는 면접 DB이므로 아래 키만 이름이 다르다.

| `local` 키 | 컨테이너의 이름 | 없으면 |
| --- | --- | --- |
| `ACCOUNT_DB_NAME` `ACCOUNT_DB_USER` | `DB_NAME` `DB_USER` | `ai_interview_account` |
| `ACCOUNT_DB_PASSWORD` | `DB_PASSWORD` | `DB_PASSWORD`를 쓴다. 빈 값으로 두면 빈 비밀번호로 접속한다 |

JWT 키는 아래 명령으로 만든다. OpenSSL 3.0의 `genpkey -outform DER`는 PKCS#1을 내므로 `pkcs8`을 거친다.

```bash
# JWT_PRIVATE_KEY
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 | openssl pkcs8 -topk8 -nocrypt -outform DER | base64 -w0
# 개인키에서 JWT_ADDITIONAL_PUBLIC_KEYS에 넣을 공개키 뽑기
printf %s "$JWT_PRIVATE_KEY" | base64 -d | openssl pkey -inform DER -pubout -outform DER | base64 -w0
```

## 배포할 때 필요한 것

- **Pod 1개**: Google 로그인 도중의 정보를 서버 메모리에 둔다. 늘리지 않는다.
- **DB**: 전용 DB와 계정을 먼저 만든다. 슈퍼유저 권한과 pgvector 확장은 필요 없지만, 계정이 DB의 소유자여야 한다. PostgreSQL 15부터는 소유자가 아니면 `public` 스키마에 테이블을 만들지 못해 Flyway가 실패한다. DB에 붙지 못하면 앱이 뜨지 않는다.

  ```sql
  CREATE ROLE ai_interview_account LOGIN PASSWORD '...';
  CREATE DATABASE ai_interview_account OWNER ai_interview_account;
  ```

- **Kafka**: 없어도 앱은 뜨고 로그인도 된다. 뜰 때 `user.withdrawn` 토픽을 선언하는데(파티션 3, 복제 1, `retention.ms=-1`), 연결이 되지 않으면 최대 30초쯤 기다린 뒤 이어서 뜬다. 실패하면 뒤에서 성공할 때까지 다시 선언하고(실패한 뒤 10초 간격), 그동안 탈퇴 소식은 `user_withdrawn_outbox`에 쌓인다. Kafka가 뜨면 재시작하지 않아도 토픽을 만들고 쌓인 소식을 보낸다. `WITHDRAWAL_PUBLISH_ENABLED=false`면 다시 선언하지 않는다.
- **SMTP**: 없어도 뜬다. 인증 코드 메일을 보내지 못해 일반 가입이 `503 EMAIL_SEND_FAILED`다.
- **probe**: `/actuator/health/liveness`, `/actuator/health/readiness`(인증 없음). readiness는 앱이 다 떴는지만 보고 DB·Kafka·SMTP 연결 상태는 보지 않는다. 기동을 기다리는 시간은 위 Kafka 대기까지 넉넉히 60초 넘게 잡는다.
- **Ingress**: `/api/v1/auth`, `/api/v1/users`, `/api/v1/admin`, `/oauth2`, `/login/oauth2`를 이 서비스로 보낸다. `/internal`과 `/.well-known/jwks.json`은 열지 않는다.

## 실행 예

compose 네트워크(`ai-interview-infra_default`)에 붙이는 예다. 전용 DB와 계정이 있어야 한다.

```bash
docker run --rm --name ai-interview-account-dev \
  --network ai-interview-infra_default -p 18083:8080 \
  -e DB_HOST=postgres -e DB_PASSWORD \
  -e KAFKA_BOOTSTRAP_SERVERS=kafka:29092 \
  -e JWT_PRIVATE_KEY -e GOOGLE_CLIENT_ID -e GOOGLE_CLIENT_SECRET \
  -e MAIL_HOST=mailpit \
  -e OAUTH2_REDIRECT_URI=http://localhost:5173/oauth2/callback \
  -e CORS_ALLOWED_ORIGINS=http://localhost:5173 \
  ai-interview-account:local

curl localhost:18083/actuator/health/readiness
```

`-e DB_PASSWORD`처럼 이름만 쓰면 셸의 환경변수를 그대로 넘긴다. 명령 기록에 비밀값이 남지 않는다.

## 측정값 (2026-12-30, 임시 PostgreSQL·Kafka·Mailpit 컨테이너, 요청 없음)

| 항목 | 값 |
| --- | --- |
| 이미지 크기 | 641MB |
| 첫 빌드 시간 | 약 3분 35초(Gradle 캐시 없음) |
| 기동 시간: `docker run` → readiness UP | 5.3~5.8초(3회). 연결이 거부되는 Kafka 주소면 46초(1회, 다른 테스트와 함께 돌림) |
| 기동 5초 뒤 메모리(`docker stats`) | 제한 없음: 421MiB / `--memory=512m`: 310MiB |
