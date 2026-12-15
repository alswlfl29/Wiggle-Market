# 실행 환경

확정 버전은 [architecture.md](architecture.md#1-기술-스택)를 따릅니다. 이 컴퓨터에는 Node.js 24.14.1·pnpm 10.34.10·Temurin JDK 21.0.13.1+2를 영구 설치하고 zsh 기본 경로와 JAVA_HOME을 설정했습니다. Maven은 backend/mvnw가 3.10.3을 준비합니다.

## 이 컴퓨터의 도구 설정

- Node·pnpm: `~/.local/share/wiggle-market/toolchains/`, JDK: `~/Library/Java/JavaVirtualMachines/temurin-21.0.13.1+2.jdk`.
- `~/.zprofile`·`~/.zshrc`가 `~/.local/share/wiggle-market/env.zsh`를 불러옵니다. 새 터미널에 자동 적용되며 기존 터미널은 `source ~/.local/share/wiggle-market/env.zsh`로 반영합니다.
- 기존 Homebrew 도구·JDK는 보존했습니다. 셸 설정 백업은 `~/.local/share/wiggle-market/backups/20261216-010500/`에 있습니다. pnpm·Maven·Playwright는 기본 사용자 저장소·캐시를 사용하며 임시 폴더에 의존하지 않습니다.

## 실행·검증 명령

| 위치 | 목적 | 명령 |
| --- | --- | --- |
| frontend | 의존성 설치 | `pnpm install --frozen-lockfile --strict-peer-dependencies` |
| frontend | 개발 실행 | `pnpm dev` → http://127.0.0.1:5173 |
| frontend | 린트·포맷 검사 | `pnpm lint`, `pnpm format:check` |
| frontend | 타입 검사·빌드 | `pnpm build` (vue-tsc 포함) |
| frontend | 컴포넌트 테스트 | `pnpm test` |
| frontend | 브라우저 준비·검증 | 최초 `pnpm exec playwright install chromium`, 빌드 후 `pnpm test:e2e` |
| frontend | 빌드 미리보기 | `pnpm preview` → http://127.0.0.1:4173 |
| backend | 개발 실행 | `./mvnw spring-boot:run` → http://127.0.0.1:8080 |
| backend | 포맷·테스트·실행 JAR 빌드 | `./mvnw verify` |
| backend | 실제 MySQL·MyBatis 연결 확인 | `./mvnw -Dtest=MySqlConnectionIT test` |
| backend | 포맷 적용 | `./mvnw spotless:apply` |
| backend | JAR 실행 | `java -jar target/wiggle-market-0.0.1-SNAPSHOT.jar` |

개발 서버는 Ctrl+C로 종료하고 로그는 콘솔에 출력됩니다. Vite의 `/api` 요청은 개발 중 127.0.0.1:8080으로 전달됩니다. 외부 호스트 공개·CORS·배포 설정은 추가하지 않았습니다.

## DB와 환경변수

기본 `db` 프로필은 backend/.env의 로컬 접속 정보로 `wiggle_market`에 연결합니다. backend에서 `./mvnw spring-boot:run`을 실행하면 됩니다. .env는 Git에서 제외하고 소유자만 읽고 쓸 수 있도록 설정했습니다.

다른 환경에서는 backend/.env.example을 .env로 복사해 설정하거나 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 환경변수로 전달합니다. 환경변수가 로컬 파일보다 우선합니다. 로컬 DB는 utf8mb4·utf8mb4_0900_ai_ci이며 현재 테이블은 없습니다. 별도 테스트 DB와 업무 테이블은 생성하지 않았고 애플리케이션도 DDL을 자동 적용하지 않습니다.

DB 없는 골격 실행은 `SPRING_PROFILES_ACTIVE=bootstrap ./mvnw spring-boot:run`으로 선택할 수 있습니다. 기본 단위 기동 테스트도 bootstrap을 명시합니다. 이 모드의 health UP은 DB 연결 성공을 의미하지 않습니다. 임베디드 DB는 사용하지 않습니다.

프론트 변수는 frontend/.env.example을 참고합니다. `VITE_` 변수는 브라우저에 공개되므로 시크릿을 넣지 않습니다. 토큰 저장·인증·공통 응답 인터셉터는 관련 기능 작업에서 명세를 확인한 뒤 구현하며 현재는 Axios 인스턴스만 준비했습니다.

## 검증 기록 — 2026-12-16

- 위 설치·개발 실행·검사·빌드·테스트 명령을 실행했습니다. 백엔드 테스트 1개, 프론트 컴포넌트 1개, Chromium 브라우저 1개가 통과했습니다. 실행 JAR와 두 개발 서버의 HTTP 응답도 확인하고 종료했습니다. 브라우저는 초기 화면·런타임 오류만 확인합니다.
- 최초 임시 도구 검증 이후 공식 배포본의 체크섬을 확인해 위 사용자 경로에 영구 설치했습니다. 새 로그인 셸에서 버전을 확인하고 기본 저장소로 재현 설치·백엔드 verify·프론트 타입/빌드·컴포넌트/브라우저 테스트를 다시 통과했습니다. 추가 환경변수 지정 없이 개발 서버의 기본 포트(8080·5173) 응답을 확인하고 종료했습니다.
- 보조 도구는 @types/node·jiti·Spotless·Wrapper를 추가했고, 설치 중 발견한 nopt 호환성 제한은 architecture.md에 기록했습니다. 잠금 파일 재현 설치·strict peer 검사·엔진 검사를 통과했습니다.
- 사용자 요청에 따라 `CREATE DATABASE IF NOT EXISTS wiggle_market`만 실행했습니다. 로컬 .env를 읽은 MySqlConnectionIT가 실제 선택 DB 이름과 MyBatis SELECT 1을 검증했고, 기본 기동도 db 프로필·HikariCP 연결·health UP을 확인했습니다. verify도 통과했습니다. 서버는 검증 후 종료했고 최종 테이블 수는 0, 테스트 DB 생성 수는 0입니다.
- MySQL은 현재 설치·연결 검증한 **8.4.13**으로 사용자 확정했습니다(2026-12-16). 버전 기준은 architecture.md와 일치하며 추가 설치·업데이트는 필요하지 않습니다.
- 업무 테이블·인증·쪽지·배치·서비스 기능, 외부 API, CI는 미검증/미구현입니다. PDF·Notion 원문·tasks는 변경하지 않았습니다. 다음 작업은 필요한 기능 명세에 따른 구현입니다.
