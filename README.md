# ai-interview-account

AI 모의 면접 시스템의 계정 서비스. 가입, 로그인(일반·Google), 토큰 발급, 회원 정보, 탈퇴, 관리자 회원 관리를 맡는다.

회원 데이터, JWT 개인키, Kafka 토픽 `user.withdrawn`은 이 서비스만 갖는다. 면접은 `ai-interview-backend`가 맡고, 이 서비스의 공개키로 토큰을 확인하며 탈퇴 소식을 받아 면접 기록을 지운다.

실행·검증 명령은 [CLAUDE.md](CLAUDE.md), 이미지와 환경변수는 [docs/docker.md](docs/docker.md), OpenAPI 명세는 [docs/openapi.md](docs/openapi.md), Git 규칙은 [CONTRIBUTING.md](CONTRIBUTING.md)를 본다.
