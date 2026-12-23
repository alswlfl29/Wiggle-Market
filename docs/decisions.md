# 확정된 명세 변경

기준 PDF·Notion API 명세 이후 사용자가 명시적으로 확정한 변경만 Codex가 기록합니다. 해당 부분만 새 결정을 따르고, 나머지는 기준 명세를 따릅니다. 기술 스택·개발 규칙은 [architecture.md](architecture.md)에서 관리합니다.

## DB ver6 · 2026-12-19

- 대상: [Notion DB ver6](https://app.notion.com/p/43b599fcb5db8134a6dbeb846125d25b) §1·3·4·5·7 및 [schema.sql](db/schema.sql).
- 사용자 확정: ver5의 수정된 컬럼표를 기준으로 불필요한 구조·기능을 제거하되 `order_reservations`는 11개 속성과 선확보→주문 전환을 유지한다. 총 26개 테이블·269개 컬럼.
- 제거: `member_tokens`·`seller_review_logs`·`report_processing_logs`, 업체 유형·사업자·별도 담당자·업체 확인 컬럼 10개, 판매글 신고·신고 처리 관련 컬럼 5개와 해당 기능·종속 제약/인덱스. 업체 등록정보 조회와 개인 거래 신고 접수·조회는 유지한다.
- `birth_date_enc`와 `reports.trade_post_id`의 NULL 허용은 컬럼표대로 유지한다. 생년월일은 입력 시 검증하고, 현재 신규 신고 접수는 서버가 거래글을 필수로 연결한다. 실제 DB 삭제·이관은 이번 요청 범위가 아니다.
- **공통 HTTP 인증 · AUTH** → `member_tokens` 제거에 따라 서버 측 `jti` 폐기·`TOKEN_REVOKED`를 제거하고 12시간 만료 기반 stateless JWT(로그아웃은 클라이언트 토큰 삭제)로 단순화한다. 상세는 [common-http.md](API/common-http.md) 참조. → **2026-12-19 · 사용자 승인 (`#74`)**
- **회원 활동지역 저장·응답 · AUTH-04/05/07/08 · SELLER-01/02 · 기능명세서 F-02** → DB ver6의 `members.region VARCHAR(100)` 기준에 맞춰, 가입·프로필 수정 요청은 `region_code`·`region_level`을 `regions` 테이블로 검증한 뒤 최하위 지역명(`name`, 동 또는 동이 없는 시군구명; 전체 도로명·상세주소 저장 금지) 문자열로 `members.region`에 저장한다. 회원 조회·가입·프로필 응답의 `member.region`도 문자열로 단순화하며, 개인 거래글(`trade_posts`)은 기존대로 `region_id` FK와 `Region` 객체를 유지한다. → **2026-12-20 · 사용자 승인**

## 선확보·주문 연결 · 2026-12-19

- **ORDER-10 · ORDER-01 · 요구사항정의서 §6 · 기능명세서 F-19~21** → 선확보(`ORDER-10`: `POST /api/v1/order-reservations`, 양의 정수 문자열 `id`, `400 INVALID_INPUT` 통일, `409 PRODUCT_RESTRICTED` 추가), 주문 연결 오류(`ORDER-01`: 비소유/미존재 `404 RESOURCE_NOT_FOUND`, 만료 `409 RESERVATION_EXPIRED`, 사용·해제됨 `409 RESERVATION_NOT_AVAILABLE`, 불일치 `409 RESERVATION_MISMATCH`, 금액 불일치 `422 PAYMENT_AMOUNT_MISMATCH` 유지), 이탈 시 즉시 자동 해제 정책 및 해제 API(`ORDER-11`: `DELETE /api/v1/order-reservations/{reservation_id}`) 확정. 상세는 [reservation-contract.md](API/주문∙결제/reservation-contract.md) 참조. → **2026-12-19 · 사용자 승인 (`#77`)**

## 쪽지 HTTP + SSE 전환 · 2026-12-19

- **기능명세서 F-11 · architecture.md §5 · MSG-04~06 · Figma WF05/E02** → 쪽지 전달 방식을 HTTP 주기 조회에서 **HTTP + SSE**로 전환 확정. 기존 `MSG-01~06` HTTP 계약과 `E01` 목록 HTTP 조회는 유지하고, `E02` 대화방 단위 SSE 구독(`MSG-07`: `GET /api/v1/conversations/{conversation_id}/stream`, `fetch` 스트리밍으로 `Authorization: Bearer` 헤더 직접 전송) 및 재연결 시 `MSG-04(after_sequence)` 누락 복구·`E02CONNECT`/`E02RECONNECT`/`E02RECOVER` 상태 매핑을 확정. 상세는 [sse-contract.md](API/쪽지/sse-contract.md) 참조. → **2026-12-19 · 사용자 승인 (`#78`)**

## 브라우저 인증 쿠키 · 2026-12-21

- **AUTH-03~05 · 공통 HTTP · MSG-07 · architecture.md §4~5** → 브라우저의 회원 인증을 `HttpOnly` 쿠키로 변경한다. 서버는 12시간 만료 stateless JWT를 쿠키로 발급하고, 브라우저는 쿠키를 자동 전송한다. 응답 본문의 `access_token`·`token_type` 및 프론트의 Bearer 헤더 주입을 제거한다. 가입 전 `signup_ticket`도 별도 `HttpOnly` 쿠키로 전달한다. 로그아웃은 서버의 쿠키 만료 응답으로 처리하며 서버 측 토큰 폐기는 도입하지 않는다. 쿠키 인증의 CSRF·출처 검증과 SSE 적용은 [common-http.md](API/common-http.md#브라우저-인증-쿠키와-로그아웃) 및 [sse-contract.md](API/쪽지/sse-contract.md) 참조. 이 결정은 #74의 무상태·12시간 만료와 #78의 HTTP+SSE 전환은 유지하고 **전달 방식만 변경**한다. → **2026-12-21 · 사용자 승인 (`#76`)**

## 티켓팅 판매 목록 필터 · 2026-12-21

- **PUBLIC-02 · contract-review.md §PUBLIC-02** → 티켓팅 판매 목록 조회(`GET /api/v1/sales`)의 상태 필터는 원문 계약인 `display_status`(`SCHEDULED`/`ON_SALE`/`SOLD_OUT`/`ENDED`/`RESTRICTED`)와 `sort`(`STARTS_ASC` 기본, `STARTS_DESC`)를 유지한다. 상세 변환본 예시에 혼재된 `sales_status`(`soon`/`onSale`) 별칭과 `start_date` 날짜 필터는 사용하지 않고 제거한다. → **2026-12-21 · 사용자 승인 (`#94`)**
- **PUBLIC-02 · 티켓팅 전체 기본순 정렬 및 판매 제한 제외 (`#272`)** → `GET /api/v1/sales`는 서버에서 `RESTRICTED`(판매 제한) 상품을 전체·필터 조회 모두에서 제외하고, `sort`에 `DEFAULT`(`판매 중 → 판매 예정 → 품절 → 판매 종료`, 동률 시 `starts_at ASC, id ASC`)를 추가한다. 프론트엔드 티켓팅 목록의 `전체` 필터에서만 `기본순`을 기본 정렬로 노출하며 `판매 제한` 상태 필터 칩은 노출하지 않는다. → **2026-12-24 · 사용자 결정 (`#272`)**

## 프로필 닉네임 금지어 판정 보류 · 2026-12-23

- **AUTH-08 · 기능명세서 F-02 · #102** → 사칭·비속어 닉네임의 금지 목록과 판정은 이번 구현 범위에서 보류한다. 닉네임 2~20자·한글/영문/숫자/밑줄·숫자만인 명칭/전화번호 형태 거부·중복 방지·본인 현재값 유지 조건은 적용한다. → **2026-12-23 · 사용자 결정: “사칭·비속어 닉네임의 금지 목록과 판정은 일단 패스”**

## 티켓팅 DB 로그 주기 수집 배치 · 2026-12-23

- **architecture.md §1 · #156** → Spring Batch는 Spring Boot 4.1.3 관리 버전(`spring-boot-starter-batch`, `ResourcelessJobRepository`)을 사용한다. 수집 대상은 `order_reservations`·`orders`·`payment_operations` 3개 테이블의 비민감 상태/작업 로그(개인정보·토큰·`payment_key`·`request_id`·`idempotency_key` 제외, 읽기 전용 조회로 결제 상태 미변경)로 확정한다. 저장 위치는 DB 스키마 변경 없이 로컬 파일(`backend/data/batch/ticketing-logs/` 하위 JSONL·체크포인트·실행 이력), 기본 주기는 5분(`app.batch.ticketing-log.fixed-delay-ms: 300000`)으로 확정한다. → **2026-12-23 · 사용자 승인 (`#156`)**

확정 시 **대상 명세·절/API ID → 변경 내용 → 확정일·사용자 결정 근거**만 짧게 남깁니다. 제안·보류·작업 경과는 변경 결정으로 기록하지 않습니다.
