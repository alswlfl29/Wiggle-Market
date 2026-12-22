# 아키텍처와 공통 규약

확정 버전으로 골격의 설치·실행·빌드를 검증했습니다. 로컬 MySQL 서버·MyBatis 읽기 연결은 확인했으며 업무 테이블·외부 API 연동은 미검증입니다. 변경 결정은 [decisions.md](decisions.md), 실행·검증 명령과 결과·검증 원칙은 [setup.md](setup.md)의 관련 절을 따릅니다.

## 1. 기술 스택

- **백엔드:** Eclipse Temurin JDK 21.0.13.1+2 · Spring Boot 4.1.3 · Maven 3.10.3 + Maven Wrapper · MyBatis Spring Boot Starter 4.1.0 · Lombok(Spring Boot 관리 버전) · SpringDoc OpenAPI 3.3.0(`/swagger-ui/index.html`, `/v3/api-docs`).
- **DB:** 로컬 MySQL 8.4.13 (8.4 LTS), SQL 수동 관리. 현재 설치·연결 검증한 버전으로 사용자 확정(2026-12-16).
- **배치:** Spring Batch (`spring-boot-starter-batch`, Spring Boot 4.1.3 관리 버전 · `ResourcelessJobRepository`), 티켓팅 DB(`order_reservations`·`orders`·`payment_operations`) 비민감 상태/작업 로그 5분 주기 수집 → 로컬 JSONL(`backend/data/batch/ticketing-logs/`) 저장.
- **선택 도입:** Pinia(공유 상태), TanStack Vue Query(복잡한 서버 캐싱), FCM(추후 검토). Vue DevTools·VueUse·nprogress는 필수가 아닙니다.

| 프론트 도구 | 고정 버전 |
| --- | --- |
| Node.js | 24.14.1 |
| pnpm | 10.34.10 |
| vue | 3.5.46 |
| vue-router | 5.5.1 |
| axios | 1.21.1 |
| vite | 8.3.8 |
| @vitejs/plugin-vue | 6.0.11 |
| typescript | 6.0.3 |
| vue-tsc | 3.4.1 |
| tailwindcss / @tailwindcss/vite | 각각 4.3.5 |
| eslint / @eslint/js | 각각 10.15.0 / 10.0.1 |
| eslint-plugin-vue | 10.12.1 |
| @vue/eslint-config-typescript | 14.9.0 |
| typescript-eslint | 8.76.0 |
| prettier / eslint-config-prettier | 각각 3.10.3 / 10.2.0 |
| vitest | 5.1.2 |
| @vue/test-utils | 2.6.0 |
| jsdom | 26.1.0 |
| @playwright/test | 1.66.0 |
| @types/node / jiti | 각각 24.10.1 / 2.6.1 |

- 프론트 직접 의존성은 표의 정확한 정식 버전으로 고정합니다. pnpm만 사용하고 `packageManager: pnpm@10.34.10`·frontend/.node-version·CI 버전을 통일하며 pnpm-lock.yaml을 커밋합니다. 재현 설치는 `pnpm install --frozen-lockfile`, npm은 pnpm 설치용입니다.
- 백엔드는 backend/pom.xml·Maven Wrapper 3.3.4로 관리하며 Spotless Maven 플러그인은 3.12.0을 사용합니다. 확정한 Spring Boot·Starter 버전을 사용하고, 프레임워크가 관리하는 의존성은 관리 버전을 따릅니다. `org.mybatis.spring.boot:mybatis-spring-boot-starter:4.1.0`의 하위 의존성을 임의로 덮어쓰지 않습니다. 버전 변경은 호환성 확인 후 반영하며 업무 테이블 연동은 후속 확인 대상입니다.

Node 24.14.1에서 설치 가능하도록 `js-beautify>nopt`만 9.0.0으로 제한했습니다. 기본 해석 버전 10.0.1은 Node 24.15.0 이상을 요구합니다. 직접 의존성과 engine-strict·peer 검사 기준은 유지하며 Vue Test Utils의 HTML 직렬화를 검증했습니다.

## 2. 프로젝트 구성

서비스 이름은 **꼬물장터**, 프로젝트 식별 이름은 `wiggle-market`입니다. 저장소에 backend/ · frontend/ · docs/ · .github/를 함께 둡니다. 로컬 폴더명은 식별 이름과 별개입니다. Java 패키지는 `com.ssafy.market`, 시작 클래스는 `com.ssafy.market.MarketApplication`이며 운영·테스트 경로는 backend/src/main/java/com/ssafy/market/ · backend/src/test/java/com/ssafy/market/입니다.

## 3. 백엔드 구조

- 도메인별 controller · service · dto/request · dto/response · domain · mapper, 공유 설정·오류·응답은 common에 둡니다. 테스트는 운영 도메인 경로에 대응합니다.
- Controller → Service → Mapper로 책임을 분리합니다. Service는 비즈니스 규칙·권한·트랜잭션을 담당하며 HTTP에 의존하지 않습니다. API는 DB 모델을 직접 반환하지 않고 응답 DTO를 사용합니다. 다른 도메인은 서비스 경계로 협력하고 예외는 근거를 남깁니다. 공통화·인터페이스 분리는 필요할 때 합니다.
- 공통 API 경로 `/api/v1`은 `WebCommonConfig`의 `WebMvcConfigurer.configurePathMatch`에서 `com.ssafy.market` 하위 `@RestController`에 자동 부여합니다. 개별 컨트롤러의 `@RequestMapping`에는 `/api/v1` 없이 리소스 경로(`/categories`, `/regions` 등)만 작성하며, `@WebMvcTest`에서는 `WebCommonConfig`를 `@Import`해 동일한 경로 계약을 검증합니다.
- 의존성 생성자 주입에는 Lombok `@RequiredArgsConstructor`를 기본으로 사용합니다.
- JSON 직렬화·역직렬화는 `application.yml`의 전역 `SNAKE_CASE` 전략(`spring.jackson.property-naming-strategy: SNAKE_CASE`)을 따릅니다. 일반 API DTO에는 반복적인 `@JsonProperty`를 생략하며, 외부 `camelCase` API(SafetyKorea 등) 전용 DTO만 `@JsonNaming` 등으로 예외 지정합니다.
- 요청 DTO와 컨트롤러 파라미터의 1차 형식 검증은 Jakarta Bean Validation(`@Valid`, `@NotBlank`, `@Size`, `@Pattern` 등)을 기본 활용하고, `GlobalExceptionHandler`로 `400 INVALID_INPUT`과 `fields` 응답을 통일합니다.
- SQL XML은 resources/mapper/<도메인>에 두고 namespace·id를 인터페이스·메서드에 맞춥니다. 값은 `#{...}` 바인딩, 동적 식별자는 허용 목록을 사용하며 snake_case↔camelCase 매핑·복잡한 resultMap을 명시합니다.

## 4. 프론트엔드 구조

| src/ 내부 위치 | 책임 |
| --- | --- |
| main.ts · App.vue · router/index.ts | 시작점·루트·라우팅 |
| layouts · views/<도메인> | 공통 골격·페이지 조합 |
| features/<도메인>/{api,components,composables,types} | 도메인별 API·UI·로직·타입 |
| components/ui · styles/{tokens.css,main.css} | 도메인 독립 UI·디자인 토큰·스타일 |
| lib/http/{client,requestInterceptor,responseInterceptor,normalizeApiError}.ts | 공통 Axios·토큰/헤더·응답·에러 정규화 |
| types/{api,apiError}.ts | ApiResponse<T>·ApiError |
| assets | 앱 리소스. 정적 파일은 frontend/public, 흐름 테스트는 frontend/e2e |

- 필요한 공통 UI → 도메인 컴포넌트 → 페이지 순서로 구현·검증합니다. Atomic Design은 설계 관점으로 활용하며 폴더·공통화·composable은 필요할 때 추가합니다.
- views는 features를 조합합니다. features→views, 공통 UI→features/views, 공통 HTTP→도메인 의존은 금지합니다. Composition API·`<script setup lang="ts">`·ref/computed를 기본으로 하고 필요 시 기능 stores를 두며 공유 상태와 서버 캐시를 중복 원본으로 관리하지 않습니다.
- 공통 Axios를 재사용하고 성공 Axios 응답의 `response.data`에서 기능 API가 데이터를 추출합니다. 인증 JWT는 서버의 `HttpOnly` 쿠키로 자동 전송하고, 변경 요청에는 공통 CSRF 헤더를 보냅니다. 실패는 ApiError로 reject하며 알림·이동은 화면 계층에서 처리합니다. 특수 응답·FormData·전송 실패·취소를 구분하고 오류를 정상 빈 데이터로 바꾸지 않습니다. 타입 선언은 런타임 검증을 대신하지 않습니다.
- 로딩·빈 결과·실패·성공을 구분하고 민감한 서버 데이터를 브라우저에 영구 보관하지 않습니다. JWT·가입 티켓은 프론트에서 보관하지 않으며 쿠키·로그아웃 계약은 [common-http.md](API/common-http.md#브라우저-인증-쿠키와-로그아웃)를 따릅니다. 단위·컴포넌트 테스트는 대상 근처 `*.spec.ts`에 둡니다.

## 5. 서비스·데이터 정책

응답·오류·JSON 필드·인증·재시도는 API 계약을 따릅니다. 확인된 공통 HTTP·전송 스키마와 API 누락·충돌 대조를 함께 확인하며, 미정 항목은 구현 전에 확정합니다. JWT를 사용하며 권한·입력은 서버가 최종 검증하고 프론트는 사용성을 보완합니다.
쪽지: HTTP + SSE 전환이 확정되었습니다(decisions.md, sse-contract.md). 기존 MSG-01~06 HTTP 계약과 E01 목록 조회는 유지하고, E02 대화방 실시간 수신에 GET /api/v1/conversations/{conversation_id}/stream(fetch 스트리밍 인증 쿠키 자동 전송)과 재연결 시 MSG-04(after_sequence) 누락 복구를 적용합니다.
- **DB:** 로컬 MySQL을 사용하며 별도 테스트 DB는 사용하지 않습니다. DB 자동 검증은 기본적으로 읽기 전용으로 수행하고 데이터 변경·초기화가 필요한 검증은 대상과 영향을 먼저 확인합니다. Flyway·Liquibase·Testcontainers는 기본 구성에서 사용하지 않습니다.
- docs/db/schema.sql에 현재 스키마, docs/db/changes/에 번호순 변경 SQL을 수동 관리합니다. 신규 DB는 최신 스키마만, 기존 DB는 후속 변경만 적용합니다. 적용 SQL은 수정하지 않고 후속 파일로 보완하며 원본 DDL을 추측하지 않습니다.
- 컬럼·제약·인덱스 변경은 이유·영향을 먼저 확인받고 스키마·명세·코드·테스트를 함께 갱신합니다. 적용 번호·일시·결과는 시크릿 없는 로컬 기록으로 관리하고 Git에 올리지 않습니다.

## 6. 검증 도구

백엔드는 JUnit Jupiter·Mockito(단위), MockMvc(API), MyBatis 테스트 지원·로컬 MySQL(DB), @SpringBootTest(통합)를 사용합니다. 프론트는 Vitest·Vue Test Utils·jsdom, 사용자 흐름은 Playwright를 사용하며 vue-tsc를 빌드와 별도로 실행합니다. 검사 선택·CI·리뷰는 [setup.md의 검증·CI·리뷰](setup.md#검증ci리뷰)를 따릅니다.

## 7. 코드 스타일

Java는 Google Java Style·Spotless·google-java-format, Vue·TypeScript는 ESLint·Prettier를 사용합니다. 공백 2칸·UTF-8·LF·끝 개행·줄 끝 공백 제거를 적용합니다. Java 기본 줄 길이 100, Prettier는 작은따옴표·세미콜론·printWidth 100·trailingComma all이며 eslint-config-prettier로 충돌을 방지합니다.

변수 camelCase, Java·Vue 컴포넌트 PascalCase, Java 패키지 소문자·상수 UPPER_SNAKE_CASE를 사용합니다. SQL은 키워드 대문자·테이블/컬럼 snake_case·조회 컬럼 명시(`SELECT *` 금지)를 따르고 JSON은 API 계약을 따릅니다. 포맷 검사는 동작 검증을 대체하지 않으며 Java 추가 정적 분석은 기본 범위에 포함하지 않습니다.
