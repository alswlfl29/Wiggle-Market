# 실행·검증 안내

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

개발 서버는 Ctrl+C로 종료하고 로그는 콘솔에 출력됩니다. Vite의 `/api` 요청은 개발 중 127.0.0.1:8080으로 전달됩니다. #76의 인증 쿠키는 이 동일 호스트 프록시 경로를 전제로 하며, HTTP `127.0.0.1` 개발 환경에서만 `Secure` 생략을 허용합니다. 배포에서는 HTTPS와 `Secure`가 필수이고, 다른 출처 배포 시 허용 Origin·자격 증명 설정을 별도 확정해야 합니다. 외부 호스트 공개·CORS·배포 설정은 추가하지 않았습니다.

## DB와 환경변수

기본 `db` 프로필은 backend/.env의 로컬 접속 정보로 `wiggle_market`에 연결합니다. backend에서 `./mvnw spring-boot:run`을 실행하면 됩니다. .env는 Git에서 제외하고 소유자만 읽고 쓸 수 있도록 설정했습니다.

다른 환경에서는 backend/.env.example을 .env로 복사해 설정하거나 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 환경변수로 전달합니다. 환경변수가 로컬 파일보다 우선합니다. #90 이후 기본 `db` 프로필 기동에는 Base64 인코딩된 32바이트 이상의 `JWT_SIGNING_KEY`도 필요하며, 쿠키 인증 쓰기 요청의 허용 출처는 `APP_ALLOWED_ORIGINS`(로컬 기본값 `http://127.0.0.1:5173`)로 지정합니다. DB 스키마는 [schema.sql](db/schema.sql)을 기준으로 하며 적용 여부는 환경별로 확인합니다. 애플리케이션은 DDL을 자동 적용하지 않습니다.

DB 없는 골격 실행은 `SPRING_PROFILES_ACTIVE=bootstrap ./mvnw spring-boot:run`으로 선택할 수 있습니다. 기본 단위 기동 테스트도 bootstrap을 명시합니다. 이 모드의 health UP은 DB 연결 성공을 의미하지 않습니다. 임베디드 DB는 사용하지 않습니다.

프론트 변수는 frontend/.env.example을 참고합니다. `VITE_` 변수는 브라우저에 공개되므로 시크릿을 넣지 않습니다. #76의 `HttpOnly` 인증 쿠키·CSRF·공통 응답 인터셉터는 관련 기능 작업에서 구현하며 현재는 Axios 인스턴스만 준비했습니다.

## 검증·CI·리뷰

검증 도구는 [architecture.md](architecture.md#6-검증-도구), 실행 명령은 위의 [실행·검증 명령](#실행검증-명령)을 참고합니다. 골격·로컬 MySQL 읽기 연결의 검증 기록은 아래에 있으며, 서비스·업무 테이블·외부 API 연동은 미검증입니다. PR·기본 브랜치 자동 검사는 `.github/workflows/ci.yml`로 구성되어 있으며(DB·시크릿 없는 `bootstrap` 검증 범위), 필수 체크 설정은 저장소 관리자가 적용합니다.

### 검증 원칙

- Codex가 변경 내용과 위험에 맞게 단위·통합·화면·회귀 검증을 선택합니다. 정상 동작과 필요한 오류·권한·경계값·중복·동시성·복구를 확인하되, 낮은 영향의 문구 수정 등에 불필요한 테스트를 만들지 않습니다.
- 별도 테스트 DB는 사용하지 않습니다. 로컬 MySQL 검증은 기본적으로 읽기 전용으로 수행하며 내장 DB로 자동 대체하지 않습니다. 데이터 변경·초기화가 필요한 검증은 대상·변경·정리 범위를 먼저 확인하고, 롤백만으로 모든 영향이 정리된다고 가정하지 않습니다.
- MySqlConnectionIT는 로컬 .env 또는 DB 환경변수로 명시적으로 실행하는 연결 검사입니다. 기본 verify에는 포함하지 않으며, wiggle_market 선택 여부와 SELECT 1만 확인합니다. 업무 테이블·데이터 검증을 대신하지 않습니다.
- 실제 서버·DB 흐름과 API 대역 화면 테스트, 외부 API의 대역·테스트 환경·실호출은 구분합니다. 실행하지 못한 검사는 이유를 적고 통과로 표시하지 않습니다.
- 결과에는 실제 명령·환경·통과/실패/미실행/해당 없음·남은 위험을 간결하게 기록합니다. 기존 오류와 이번 변경의 오류를 구분하며 검증 통과를 위해 테스트를 무력화하지 않습니다.

### 일반 회원 프로필·로그아웃 (#102)

- 2026-12-23 · JDK 21.0.13.1: `backend/`에서 `./mvnw -Dtest=MemberProfileServiceTest,ProfileAndLogoutMockMvcTest,MemberAuthAndMeWebMvcContractTest,RegionServiceTest test` 56개 통과. `./mvnw verify` 전체 463개 통과(실패·오류·건너뜀 0), Spotless·JAR 빌드 통과.
- `./mvnw -Dtest=MemberProfileMapperReadOnlyIT -Dspring.config.import=optional:file:<기존 .env>[.properties] test`로 실제 MySQL SELECT 및 닉네임/지역/동시 변경 SQL의 EXPLAIN 1개 통과. 회원·거래글 쓰기는 수행하지 않았다. 중복 경합은 DuplicateKeyException 대역 검증이며 실제 DB 동시 쓰기·브라우저 탭 검증은 미실행이다.
- [AUTH-08 로컬 계약](API/인증회원/profile-contract.md) 참조. 사칭·비속어 금지 목록·판정은 사용자 결정(2026-12-23)에 따라 이번 구현 범위에서 보류한다. 로그아웃의 탭 알림·캐시/SSE 정리는 #141 범위다.

### 회원 프로필 화면·탭 인증 정리 (#141)

- 2026-12-23 · Node 24.14.1: `frontend/`에서 `pnpm lint`, `pnpm format:check`, `pnpm build` 통과. 최종 `pnpm test` 81개 파일·414개 테스트 통과. 최종 검토에서 추가한 HTTP 요청 일괄 취소·배송지 초안 초기화는 관련 테스트 및 빌드를 다시 실행해 확인했다.
- Chromium API 대역 E2E: `pnpm test:e2e e2e/member-profile.spec.ts e2e/mypage.spec.ts e2e/messages.spec.ts e2e/message-detail.spec.ts e2e/auth-signup.spec.ts` 대상 23개 시나리오 통과. 접근성 레이블과 로그아웃 이동 기대값 수정 후 `member-profile.spec.ts`·`message-detail.spec.ts` 11개를 재실행해 모두 통과했다. 닉네임/지역 단독 수정·주소 취소·실패 입력 유지·다중 탭 로그아웃/만료·개인 저장소 정리·SSE 복구 중단·탭 재활성화 시 인증 확인을 포함한다.
- 실제 검증(2026-12-23): `backend/`에서 `./mvnw -Dtest=MemberProfileMySqlE2eIT -Dprofile141.mysql.write=true -Dspring.config.import=optional:file:<기존 .env 절대 경로>[.properties] test` 실행. Chromium → Vite(5189) → 실제 Tomcat(무작위 포트) → 로컬 MySQL 흐름으로, API 대역 없이 8개 시나리오 묶음을 확인했다. 401/403/400, 현재 닉네임 유지, 중복 409와 입력 유지, 닉네임 저장·새로고침, 실제 동시 변경 200/409, 만료 쿠키의 401·다중 탭 정리, 실제 로그아웃 204·쿠키 삭제·개인 캐시 및 후속 요청 중단이 통과했다.
- 외부 실호출: 카카오 CDN·주소 검색 위젯·검색 결과 선택 → 지역 매핑 → DB 저장·새로고침, 네이버 `pstatic.net` 공개 기본 이미지 디코딩, 네이버 인증 시작 302 및 실제 제공자 로그인 화면 로드를 확인했다. 네이버 실계정 로그인·동의·토큰 교환은 미실행이다. 합성 회원의 쿠키는 앱의 기존 JWT/CSRF 발급 서비스로 만들었으며 OAuth 성공 검증을 대신하지 않는다.
- **전체 실연동 검사 실패/차단:** `GET /api/v1/conversations/{conversation_id}/stream`이 실제 서버에서 `404 RESOURCE_NOT_FOUND`를 반환하고 현재 백엔드에 `MSG-07` 엔드포인트가 없다. 실제 SSE 연결 수립·연결 종료는 검증할 수 없으며 통과로 처리하지 않는다. 다른 시나리오를 계속 검증한 뒤 JUnit 래퍼도 실패 1개로 종료했다. 백엔드 SSE 신규 구현은 이번 검증에 포함하지 않았다.
- 합성 회원·카테고리·지역·거래글·대화만 생성하고 생성 ID만 정리했다(잔여 0). 기존 7개 테이블의 행별 지문 보존 및 기존 거래글 지역 불변을 확인했다. 기존 데이터·스키마·다른 서버는 변경하지 않았으며 사용한 자동 증가 번호의 공백은 남는다. 사진 편집 추가와 금지어 판정은 도입하지 않는다.

### 비공개 질문·업체 답변 MySQL 쓰기·경합 검증 (#97·#125)

`QuestionMySqlIT`는 로컬 `wiggle_market`의 실제 MySQL 검증이며 기본 `verify`에는 포함되지 않습니다. 테스트 데이터 생성·정리가 허용된 환경에서 DB 환경변수 또는 로컬 `.env`를 준비하고 `backend/`에서 실행합니다. 다른 작업 폴더의 설정을 재사용할 때는 해당 파일을 `spring.config.import`로 명시하며 시크릿을 복사·기록하지 않습니다.

```bash
./mvnw -Dtest=QuestionMySqlIT -Dqa97.mysql.write=true test
```

- 고유 실행 식별자로 회원·역할·업체·분류·인증 유형·상품·판매글을 새로 만들고, 질문·답변을 해당 판매글 안에서만 생성·변경합니다. 종료 시 생성한 ID와 판매글 범위만 정리하고, 관련 9개 테이블의 기존 행별 지문을 메모리에서 전후 비교합니다. 기존 행 원문을 Java로 조회하거나 로그에 출력하지 않으며 FK 해제·DDL·AUTO_INCREMENT 재설정은 하지 않습니다. 테스트 후 자동 증가 번호의 빈 구간은 남습니다.
- 질문 서비스·MyBatis와 서로 다른 실제 DB 연결로 답변↔수정, 답변↔삭제, 수정↔삭제 및 중복 삭제의 잠금 대기·커밋 결과를 확인합니다. 답변 등록·수정·삭제는 #125의 운영 서비스·MyBatis를 사용합니다. 중복 답변·삭제 후 재답변·오래된 답변 삭제 요청·질문 `updated_at` 유지도 검증합니다. 질문·현재 답변 동시 삭제, 강제 롤백, 미커밋 삭제 중 일관된 조회도 검증합니다.
- 2026-12-22: 사용자 승인 범위의 테스트 데이터만 사용해 MySQL 8.4.13에서 11개 테스트 통과(실패·오류·건너뜀 0). 기존 9개 테이블 행 보존·생성 데이터 잔여 0 확인. 업체 답변 API 자체의 HTTP 검증은 #125 범위입니다.

- #125 로컬 검증(2026-12-22): JDK 21.0.13.1에서 `./mvnw verify` 282개 통과(업체 답변 단위 16개·HTTP 대역 13개 포함). `QuestionMapperReadOnlyIT` 1개는 기존 로컬 설정을 `spring.config.import`로 참조해 실제 MySQL SELECT로 통과했다. 사용자 허용 후 `./mvnw -Dtest=QuestionMySqlIT -Dqa97.mysql.write=true test`도 동일 설정 참조로 실행해 MySQL 8.4.13에서 14개 통과(실패·오류·건너뜀 0). 중복 답변·질문 삭제 경합·재답변 후 오래된 삭제 요청·질문 시각 유지·삭제 DTO를 확인했으며 기존 9개 테이블 행 보존 및 생성 데이터 잔여 0을 검증했다. HTTP는 MockMvc 대역 검증이며 실제 HTTP 서버 호출과 구분한다.

### 업체 판매글 선택 목록 (#126)

- 2026-12-22 · Node.js 24.14.1·pnpm 10.34.10: `frontend/`에서 `pnpm lint`, `pnpm format:check`, `pnpm build` 통과. `pnpm test` 223개 통과. Chromium API 대역 회귀 41개 통과(신규 업체 목록 3개 포함). 다른 worktree의 서버를 건드리지 않도록 검증 전용 Playwright 설정에서 preview를 `127.0.0.1:4176`으로 분리했다. 실제 서버·DB·외부 API 호출 검증은 미실행이다.
- F01/F06/F07은 `PRODUCT-01`로 본인 판매글을 조회한다. 상태 건수는 서버 응답을 사용하고 질문 필터는 서로 겹칠 수 있다. 검색·기간·필터는 URL, 복귀 페이지 수·스크롤·미제출 검색어는 일시 메모리로 유지하며 복귀 시 데이터를 다시 조회한다.
- `/seller/sales/:saleId/orders`·`questions`는 `PRODUCT-06/08`로 소유권과 선택 판매글·건수를 확인하는 진입 화면이다. 주문 목록·상세(`PRODUCT-06/07`, #145)는 `/seller/sales/:saleId/orders[/:orderId]`에서 마스킹된 수령정보만 표시하며 업체 취소 액션은 없다. 질문 목록·상세·답변 작성/수정/삭제(`PRODUCT-08/09`, `QA-06~08`, #146)는 `/seller/sales/:saleId/questions[/:questionId]`에서 연결한다. 상품 등록·수정 폼은 기존 후속 이슈(#124·#153) 범위이며 이번에는 진입 경로와 수정 제한 안내를 제공한다.

### 업체 판매글 Q&A·답변 화면 (#146)

- 질문 목록은 검색·기간·답변 상태와 서버 건수를 표시한다. 상세 복귀 시 검색·필터·조회 페이지 수·스크롤·미제출 검색어를 복원하고 서버 데이터는 다시 조회한다. 답변 입력은 화면 메모리에만 유지하며 삭제 질문·접근 거부 시 원문을 표시하지 않는다.
- 2026-12-22 · Node.js 24.14.1·pnpm 10.34.10: `frontend/`에서 `pnpm lint`, `pnpm format:check`, `pnpm build` 통과. `pnpm test` 306개 통과. Chromium API 대역 Q&A 8개 및 판매글·주문 회귀 5개 통과. `pnpm test:e2e --config playwright.issue146.config.ts seller-questions.spec.ts seller-sales.spec.ts seller-orders.spec.ts`로 시작해 Q&A 추가 시나리오는 같은 임시 설정으로 해당 파일을 재검증했다. 임시 설정은 기존 서버 재사용 없이 preview의 호스트·포트를 `127.0.0.1:4186`으로 분리하고 검증 후 제거했다.
- 대기→답변→수정→삭제 확인/취소→재답변, 중복 답변·질문 삭제·답변 수정 경합, 실패/인증 만료 시 입력 유지, 2000자 경계, 권한/판매글 소속, 필터·추가 페이지·복귀 위치, 320px 목록/상세를 확인했다. 위 화면 검증 결과는 API 대역 기준이며 실제 서버·DB 연동 결과는 아래에 별도 기록한다.

#### 실제 브라우저·HTTP·MySQL 연동 검증 (#146)

DB 쓰기 검증이 허용된 환경에서 `frontend/` 의존성과 Chromium을 준비한 뒤 `backend/`에서 실행한다. DB 설정은 위 MySQL 검증과 동일하며, 다른 작업 폴더의 `.env`는 `spring.config.import`로만 참조한다.

```bash
./mvnw -Dtest=QuestionMySqlIT -Dqa97.mysql.write=true -Dqa146.browser=true test
```

- `QuestionMySqlIT`의 기존 고유 실행 식별자·테스트 데이터 생성/정리·기존 행 지문 비교를 재사용한다. 서버는 실제 `db` 프로필과 임의 포트로 기동하고 자동 주문 만료 작업이 비활성화됐는지 확인한다. 브라우저 실행기 `frontend/e2e/integration/seller-questions.mysql.mjs`는 Vite `127.0.0.1:5186`에서 실제 API 서버로 프록시하며 API 대역을 사용하지 않는다. 기본 테스트/대역 E2E에서는 이 쓰기 검증을 실행하지 않는다.
- 테스트 회원용 인증은 운영 JWT·CSRF 발급 서비스를 사용하고 쿠키를 격리된 브라우저 컨텍스트에 설정한다. 인증값은 자식 프로세스 표준입력으로만 전달하며 파일·명령 인자·로그에 남기지 않는다. 네이버 OAuth 실호출은 이번 Q&A 검증 범위에 포함하지 않는다.
- 2026-12-22 · 사용자 허용 범위에서 JDK 21.0.13.1·Node.js 24.14.1·MySQL 8.4.13으로 위 명령을 실행했다(기존 로컬 `.env`를 `spring.config.import`로 참조). **15개 통과, 실패·오류·건너뜀 0**: 기존 MySQL 저장/경합 회귀 14개와 실제 브라우저 통합 1개(내부 6개 시나리오). 별도 `MySqlConnectionIT`의 실제 SELECT 연결 검사 1개도 통과했다. 프론트 `pnpm lint`·`pnpm format:check` 및 백엔드 Spotless 검사 통과.
- 실제 브라우저 시나리오: 검색/답변 상태·건수·등록→2000자 수정→삭제 확인/취소→삭제→새 답변, 중복 답변 후 입력 유지·수정, 질문 삭제 경합·삭제 DTO 원문 부재, 현재 답변 삭제 중 수정 경합·재답변, 미인증/역할/타업체/CSRF 거부, 21개 질문의 추가 페이지·검색/필터/스크롤 복귀. 브라우저 런타임 오류 0.
- 검증 후 관련 9개 테이블의 기존 행 지문이 일치했고 생성 데이터 잔여 0을 확인했다. 서버·Vite·Chromium은 종료했다. DDL·기존 행 수정·외래키 해제·자동 증가 번호 초기화는 수행하지 않았다.

### 시작 전 상품·판매 통합 수정 (#152)

- 2026-12-22 · JDK 21.0.13.1: `backend/`의 `./mvnw verify` 376개 통과(상품 등록·수정 서비스 31개, HTTP MockMvc 7개 포함). 양쪽 version 충돌·검사/잠금 대기 중 기존 시작 시각 경과·미래 시작일로 우회·주문 생성·기존 취소 주문·검사/파일/정책 변경·저장 실패 시 롤백 요청을 대역으로 확인했다.
- `./mvnw -Dtest=ProductRegistrationMapperReadOnlyIT test`는 기존 로컬 `.env`를 `spring.config.import`로 참조해 실제 MySQL에서 1개 통과했다. SELECT 및 EXPLAIN으로 새 조회·잠금·조건부 수정·연관행 삭제 SQL의 바인딩/실행 계획을 확인했으며 데이터·스키마는 변경하지 않았다.
- 사용자 승인 후 `./mvnw -Dtest=ProductSaleMySqlIT -Dproduct152.mysql.write=true test`를 기존 `.env`의 `spring.config.import` 참조로 실행했다. MySQL 8.4.13에서 13개 통과(실패·오류·건너뜀 0). 운영 상품 등록·수정/주문 생성 서비스·MyBatis·실제 트랜잭션을 사용하고 외부 인증·리콜 응답과 검사 시각만 대역으로 제어했다.
- 두 편집 요청 중 한 건만 전체 커밋, products/sales 잠금 대기 중 시작 시각 경과, 주문 커밋 후 수정 거부(확보/판매 집계가 0으로 복원된 만료 주문 포함), 수정 커밋을 기다린 주문의 최신 가격·스냅샷 반영을 확인했다. 잠금 대기는 `performance_schema.data_lock_waits`에서 생성한 행 범위로 확인했다. 저장 후반의 실제 중복 키 오류 및 명시적 롤백 뒤 상품·판매·이미지·검사·양쪽 version·시각 전체 보존과 다른 연결에서 미커밋 변경이 보이지 않는 것도 확인했다.
- 고유 실행 식별자의 검증용 회원·역할·업체·품목 정책·파일 메타데이터·상품·판매·확보·주문만 생성한다. 모든 테스트 스레드 종료 후 생성한 ID/판매자 범위만 정리하며, 관련 17개 테이블의 기존 행별 지문 보존·검증 데이터 잔여 0을 확인했다. 기존 행 원문/시크릿은 출력하지 않고 다른 작업 폴더·프로세스·DB 스키마·FK·AUTO_INCREMENT 설정을 변경하지 않는다. 사용한 자동 증가 번호의 빈 구간은 남는다.
- 2026-12-22: `./mvnw -Dtest=ProductSaleHttpExternalIT -Dproduct152.http.write=true -Dspring.config.import=optional:file:<기존 .env>[.properties] test`로 실제 임베디드 HTTP 서버(Tomcat 무작위 포트)·MySQL 8.4.13·SafetyKorea 인증/국내외 리콜 실호출 3개 통과. 무인증 401·구매자 403·CSRF 누락 403, PRODUCT-02 검사(인증 SUCCESS/MATCH, 리콜 EMPTY), 등록 201, 올바른 version 수정 200(양쪽 version 2), 오래된 version 409(기존값 보존)를 확인했다. 검증용 회원·품목·상품·판매·파일만 만들고 종료 시 모두 삭제했다(잔여 0).
- 한계: 네이버 OAuth 로그인은 대화형이라 실호출하지 않았고, 세션 쿠키는 앱의 토큰 서비스로 검증용 회원에게 발급했다. 공개된 실제 인증번호·모델명(`product152.cert`/`product152.model`로 변경 가능)을 조회에 사용했고 데이터는 저장하지 않았다. `ProductSaleHttpExternalIT`도 기본 `verify`에서는 실행되지 않는다.

### 쪽지 전송·이력·화면 반영 순번 (#120)

- 계약은 [message-contract.md](API/쪽지/message-contract.md)와 기존 MSG-04~06을 따른다.
- 2026-12-23 · JDK 21.0.13.1: `./mvnw -Dtest=MessageServiceTest,MessageControllerMockMvcTest,ConversationServiceTest,ConversationControllerMockMvcTest test` 45개 통과. 실제 서비스와 Mapper 대역으로 인증/역할/CSRF·404·UUID 중복/충돌·문자열 타입·서버 전용 필드 거부·Unicode 길이·커서·seen 단조증가를 확인했다.
- 최종 전체 검증: `./mvnw verify` 495개 통과(실패·오류·건너뜀 0), Spotless 검사와 실행 JAR 빌드 성공.
- 실제 MySQL: `./mvnw -Dtest=MessageMapperReadOnlyIT,MessageMySqlConcurrencyIT -Dmessage.mysql.write.enabled=true test` 3개 통과. worktree에서는 기존 로컬 `.env`를 `-Dspring.config.import=optional:file:<기존 .env 절대 경로>[.properties]`로 참조한다. 읽기 검증 2개는 쓰기 없이 조회 SQL과 합성 CTE로 새 쪽지 집계 제외 조건을 확인한다. 쓰기 검증은 기본 `verify`에 포함되지 않으며 실행마다 데이터 쓰기 승인 범위를 확인한다.
- 승인된 합성 데이터로 동일 UUID 8개 동시 요청의 단일 저장, 다른 UUID 8개 동시 전송, 다른 본문/다른 대화 UUID 경합, 발신자별 UUID 독립성, 기존 SYSTEM Mapper와 USER 동시 저장, 연속 순번/최근 시각, 트랜잭션 롤백, 페이지 전체 복구/빈 after, seen 역순·범위·SYSTEM/내발신 제외, 65536 코드 포인트 본문, 비참여자 거부, 완료/삭제 글의 기존 대화 전송을 실제 서비스·MyBatis·DB에서 확인했다.
- 생성한 회원 3명·카테고리/지역 각 1개·거래글/대화 각 2개·예약 1개와 쪽지만 ID로 삭제했고 검증용 회원 잔여 0을 확인했다. 기존 데이터·스키마는 변경하지 않으며 사용한 자동 증가 번호의 빈 구간은 남는다. 실제 HTTP 네트워크/SSE 구독은 이 검증 범위에 포함하지 않는다.

### 쪽지 상세·전송·누락 복구 화면 (#140)

- `frontend/`: `pnpm lint`, `pnpm format:check`, `pnpm build` 통과. `pnpm test` 385개 통과 후, 최종 검토에서 시스템 메시지·재연결 시 거래 상태/전송 권한 갱신을 보완하고 관련 `MessageDetailView.spec.ts`, `messageDetailApi.spec.ts` 20개와 대상 ESLint·수정본 빌드를 다시 통과했다.
- Chromium API 대역: `pnpm exec playwright test --config /private/tmp/wiggle-market-140-playwright.config.mjs message-detail.spec.ts messages.spec.ts navigation-layout.spec.ts` 14개 통과. 임시 설정은 기존 Playwright 설정의 검증 서버만 `127.0.0.1:4189`로 분리했다. 기본 설정에서는 같은 파일들을 `pnpm test:e2e -- message-detail.spec.ts messages.spec.ts navigation-layout.spec.ts`로 실행할 수 있다.
- UUID 재시도·입력 보존, 복구 페이지 커서·빈 after·ID 중복 제거·렌더 후 seen, 재연결·시스템/본인 메시지·이전 이력, 이탈/로그아웃/401·403·404 중단을 대역으로 검증했다. 실제 서버·DB·SSE 연동은 미실행이며, 기준 `main`에는 MSG-07 `/stream` 백엔드 구현이 없다.

### CI와 사람 검토

로컬 설치·검증이 재현되면 같은 런타임·잠금 파일·명령으로 `.github/workflows/ci.yml`을 구성하고 PR·기본 브랜치 업로드 시 검증합니다. 빈 검사로 통과 처리하지 않으며 의도적인 실패가 감지되는지 확인한 뒤 필수 체크를 설정합니다.

CI는 자동 검사, 사람 리뷰는 요구사항·설계·사용성 판단입니다. Codex는 일반 PR에 변경·검증·남은 사항을 남기고 검토 의견을 반영합니다. Draft는 사용자가 요청한 경우에만 사용합니다. 필수 체크 결과를 확인하고 사람이 리뷰·병합을 결정합니다. 병합에는 최소 1명의 승인이 필요하며, 예외 절차는 아직 정하지 않았습니다. 개발 중 검증과 개발 완료 후 전체 QA는 구분하며 CD는 현재 범위에서 제외합니다.

### 선행 이슈 완료 알림

`.github/workflows/notify-issue-dependents.yml`이 기본 브랜치에 병합되면 이후 `Completed`로 닫는 이슈에서 실행됩니다. 같은 저장소의 실제 `Blocking` 관계를 조회해 열린 후속 이슈의 현재 Assignees를 댓글로 멘션합니다. 본문의 `#번호` 언급이나 Sub-issues 소속만으로는 알리지 않습니다.

- 남은 선행 이슈와 PR의 `main` 병합·추가 착수 조건 확인을 안내합니다. `Not planned`로 닫은 선행 이슈는 완료로 간주하지 않습니다.
- 담당자 없는 후속 이슈와 이미 닫힌 후속 이슈는 건너뜁니다. 담당자 지정은 자동 변경하지 않습니다.
- 완료 이슈 ID·완료 시각의 봇 댓글 표식으로 재실행 중복을 막습니다. 재오픈 후 새로 완료하면 다시 알립니다. 담당자를 나중에 바꾸어도 과거 알림을 자동 재발송하지 않습니다.
- API 오류는 Actions 실패로 표시합니다. **Actions → Notify issue dependents → 실패한 실행 → Re-run failed jobs**로 재시도하면 이미 게시한 댓글은 건너뜁니다.
- 별도 PAT·시크릿 없이 작업별 `GITHUB_TOKEN`의 `issues: write` 권한을 사용합니다. 실제 수신은 각 담당자의 GitHub 알림 설정을 따릅니다.

로컬 대역 검증: 저장소 루트에서 `node --test .github/tests/notify-issue-dependents.test.cjs`. 실제 이슈를 닫거나 댓글을 보내지 않습니다. 운영 실발송은 병합 후 실제 선행 이슈 완료 시 Actions 실행 기록과 후속 이슈 댓글로 확인합니다.

## 검증 기록 — 2026-12-16

- 위 설치·개발 실행·검사·빌드·테스트 명령을 실행했습니다. 백엔드 테스트 1개, 프론트 컴포넌트 1개, Chromium 브라우저 1개가 통과했습니다. 실행 JAR와 두 개발 서버의 HTTP 응답도 확인하고 종료했습니다. 브라우저는 초기 화면·런타임 오류만 확인합니다.
- 최초 임시 도구 검증 이후 공식 배포본의 체크섬을 확인해 위 사용자 경로에 영구 설치했습니다. 새 로그인 셸에서 버전을 확인하고 기본 저장소로 재현 설치·백엔드 verify·프론트 타입/빌드·컴포넌트/브라우저 테스트를 다시 통과했습니다. 추가 환경변수 지정 없이 개발 서버의 기본 포트(8080·5173) 응답을 확인하고 종료했습니다.
- 보조 도구는 @types/node·jiti·Spotless·Wrapper를 추가했고, 설치 중 발견한 nopt 호환성 제한은 architecture.md에 기록했습니다. 잠금 파일 재현 설치·strict peer 검사·엔진 검사를 통과했습니다.
- 사용자 요청에 따라 `CREATE DATABASE IF NOT EXISTS wiggle_market`만 실행했습니다. 로컬 .env를 읽은 MySqlConnectionIT가 실제 선택 DB 이름과 MyBatis SELECT 1을 검증했고, 기본 기동도 db 프로필·HikariCP 연결·health UP을 확인했습니다. verify도 통과했습니다. 서버는 검증 후 종료했고 최종 테이블 수는 0, 테스트 DB 생성 수는 0입니다.
- MySQL은 현재 설치·연결 검증한 **8.4.13**으로 사용자 확정했습니다(2026-12-16). 버전 기준은 architecture.md와 일치하며 추가 설치·업데이트는 필요하지 않습니다.
- 업무 테이블·인증·쪽지·배치·서비스 기능, 외부 API, CI는 미검증/미구현입니다. PDF·Notion 원문·tasks는 변경하지 않았습니다. 다음 작업은 필요한 기능 명세에 따른 구현입니다.
