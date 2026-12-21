# 선확보(ORDER-10) · 주문 연결(ORDER-01) · 이탈 해제 정책 확정 계약

- **확정일**: 2026-12-19
- **대상 이슈**: [#77](https://github.com/alswlfl29/Wiggle-Market/issues/77) (`[문서] 선확보 API와 수량 변경·이탈 정책 확정`)
- **기준 문서**:
  - [요구사항정의서.pdf](../../요구사항정의서.pdf) §3, §4(REQ-F-026~030, REQ-F-033), §6
  - [기능명세서.pdf](../../기능명세서.pdf) F-18~F-21
  - [데이터베이스 설계도.pdf](../../데이터베이스%20설계도.pdf) §6.1~6.2 (`order_reservations`, `orders`)
  - [ORDER-10 재고 확보.pdf](재고%20확보.pdf) · [ORDER-01 주문 생성.pdf](주문%20생성.pdf)
- **적용 범위**: 본 문서는 사용자 승인(2026-12-19)으로 확정된 로컬 계약이며, 확정 변경 요약은 [decisions.md](../../decisions.md)에 기록한다. 기존 PDF 원본은 교체하지 않는다.

---

## 1. ORDER-10 재고 확보 API 확정 계약

`ORDER-10` 신규 설계안을 채택하고, 공통 HTTP 계약 및 F-18/F-20 제한 정책에 맞춰 아래 사항을 보완·확정한다.

| 항목 | 확정 내용 |
| --- | --- |
| API ID | `ORDER-10` |
| Method / Path | `POST /api/v1/order-reservations` |
| 인증 / 권한 | [#76 인증 쿠키](../common-http.md#브라우저-인증-쿠키와-로그아웃) 필수 · `MEMBER` |
| 화면 / 요구사항 | 화면 `B03` (수량 선택 → 구매하기) · `REQ-F-026, REQ-F-027, REQ-F-028, REQ-F-029, REQ-F-030, REQ-F-033` (`F-19~F-21`) |
| 요청 Body | `{ "client_request_id": UUID, "sale_id": ID(양의 정수 문자열), "quantity": integer(1..100) }` — 배송지·`order_agreed` 미포함 |
| 성공 응답 | 신규 확보 `201 Created`, 동일 `client_request_id` + 동일 정규화 입력 재요청 `200 OK` (현재 상태 반환) |

### 1.1 응답 `data` 스키마 (`Reservation`)

```json
{
  "data": {
    "id": "901",
    "sale_id": "801",
    "quantity": 1,
    "state": "HELD",
    "created_at": "2026-12-14T01:00:00.000000Z",
    "expires_at": "2026-12-14T01:30:00.000000Z"
  },
  "meta": {
    "request_id": "req-order-10-20261214-001",
    "server_time": "2026-12-14T01:00:00.000000Z"
  }
}
```

- `id`, `sale_id`: 공통 HTTP 계약 및 DB `BIGINT UNSIGNED`에 맞춰 **양의 정수 문자열**을 사용한다. (`ORDER-10` PDF 예시 `"rsv-901"`은 예시값이며 접두어 포맷 계약으로 채택하지 않는다.)
- `state`: DB `order_reservations.state`와 일치하는 `HELD | CONSUMED | RELEASED`. 동일 `client_request_id`·동일 입력 재요청 시 현재 시점의 `state`를 그대로 반환한다.
- `expires_at`: `created_at + 30분` (최초 확보 시점 기준 고정).

### 1.2 확정 오류 코드 (`ORDER-10`)

| HTTP 상태 | 오류 코드 | 조건 | 비고 |
| --- | --- | --- | --- |
| `400` | `INVALID_INPUT` | `quantity`(1..100 범위 밖 등) 또는 `client_request_id`(UUID)·`sale_id` 형식 오류 | 신규 설계안 `INVALID_REQUEST`를 공통 계약 `INVALID_INPUT`으로 통일 |
| `404` | `RESOURCE_NOT_FOUND` | 판매 대상(`sale_id`)을 찾을 수 없음 | — |
| `409` | `SALE_NOT_STARTED` | 판매 시작 시각 전 | — |
| `409` | `SALE_ENDED` | 판매 종료 시각 경과 | — |
| `409` | `PRODUCT_RESTRICTED` | 저장된 리콜·인증 제한 상태의 판매글 | F-18/F-20 제한 판매글 신규 확보 차단 반영 추가 |
| `409` | `SOLD_OUT` | 확보 가능한 가용 재고 부족 | — |
| `409` | `MEMBER_LIMIT_EXCEEDED` | 회원별 누적 구매 한도 초과 (기존 `HELD` 확보 + 미취소 주문 + 신규 수량) | — |
| `409` | `IDEMPOTENCY_CONFLICT` | 같은 `client_request_id`에 다른 `sale_id` 또는 `quantity` | — |

*(공통 인증·권한 오류 `401`/`403`은 공통 HTTP 계약을 따른다.)*

---

## 2. ORDER-01 주문 생성 연결 및 오류 확정 계약

- **연결 규칙**: `POST /api/v1/orders` 요청의 `reservation_id`(양의 정수 문자열)는 `ORDER-10` 응답의 `data.id`를 사용한다. `client_request_id`는 확보 UUID와 **별도의 주문 전용 UUID**를 사용한다.
- **검증 및 원자 전환**: 본인 소유·`state = 'HELD'`·`now < expires_at`인 미사용 확보 건을 잠근 뒤 `sale_id`·`quantity` 일치, 배송지·`order_agreed=true`·서버 계산 금액(`단가 × 수량 + 주문당 고정 배송비`)을 검증한다.
- **기한·집계 승계**: 주문 생성과 `order_reservations.state = 'CONSUMED'`(`consumed_at = NOW(6)`)를 동일 트랜잭션으로 커밋한다. `orders.expires_at`은 확보의 `expires_at`을 그대로 복사하며 **연장하지 않는다**. `sales.held` 및 `sale_member_usage.held`는 증감하지 않는다(이중 차감 금지; 0원 `NO_CHARGE` 확정은 `held → sold` 1회만 이동).

### 2.1 확정 오류 코드 (`ORDER-01` 예약·금액·멱등 관련)

| HTTP 상태 | 오류 코드 | 조건 | 비고 |
| --- | --- | --- | --- |
| `404` | `RESOURCE_NOT_FOUND` | `reservation_id`가 존재하지 않거나 요청 회원 소유가 아님 | 타인 비공개 확보 존재 노출 방지 |
| `409` | `RESERVATION_EXPIRED` | 확보 건의 `expires_at`이 경과함 (`now >= expires_at`) | 만료 확보 재활성화 금지 |
| `409` | `RESERVATION_NOT_AVAILABLE` | 확보 건이 이미 주문에 사용(`CONSUMED`)되었거나 해제(`RELEASED`)됨 | 중복 전환·해제 건 재사용 금지 |
| `409` | `RESERVATION_MISMATCH` | 요청의 `sale_id` 또는 `quantity`가 확보 건과 불일치 | DB 복합 FK `(reservation_id, buyer_id, sale_id, quantity)`와 정합 |
| `409` | `IDEMPOTENCY_CONFLICT` | 같은 주문 `client_request_id`에 다른 정규화 입력 | — |
| `422` | `PAYMENT_AMOUNT_MISMATCH` | 서버 계산 금액 불일치 | 변환 전 API 원문 HTTP `422` 유지 확정 |

---

## 3. 선확보 즉시 해제 API 확정 계약 (`ORDER-11`)

이탈 시 즉시 자동 해제 정책을 지원하기 위해 미사용 확보 건의 명시적 해제 엔드포인트를 확정한다.

| 항목 | 확정 내용 |
| --- | --- |
| API ID | `ORDER-11` (선확보 해제, `#77`에서 신규 확정) |
| Method / Path | `DELETE /api/v1/order-reservations/{reservation_id}` |
| 인증 / 권한 | [#76 인증 쿠키](../common-http.md#브라우저-인증-쿠키와-로그아웃) 필수 · `MEMBER` (본인 소유 확보 건만 허용) |
| 성공 응답 | `200 OK`, `data: Reservation` (`state: "RELEASED"`) |

### 3.1 처리·트랜잭션·멱등 규칙

1. 잠금 순서(`sales → sale_member_usage → order_reservations`)를 준수해 본인 소유 확보 건을 조회·잠근다.
2. `state = 'HELD'`인 경우: 동일 트랜잭션에서 `state = 'RELEASED'`, `released_at = NOW(6)`로 갱신하고 `sales.held -= quantity`, `sale_member_usage.held -= quantity`를 1회 반환한다. (DB `ck_order_reservations_6`: `released_at >= created_at`으로 만료 전 해제를 이미 허용한다.)
3. `state = 'RELEASED'`인 경우(이미 해제 또는 만료 반환됨): 재고·한도를 추가 반환하지 않고 `200 OK`로 현재 `Reservation` 상태를 반환한다(멱등).
4. `state = 'CONSUMED'`인 경우(이미 주문 전환 완료): 해제할 수 없으며 `409 RESERVATION_NOT_AVAILABLE`을 반환한다(주문 취소는 `ORDER-07` 전체 취소 경로만 허용).
5. 미존재 또는 타인 소유인 경우: `404 RESOURCE_NOT_FOUND`를 반환한다.

---

## 4. 확보 뒤 이동·수량 변경·이탈·재진입 시나리오별 계약

**확정 정책**: **이탈 시 즉시 자동 해제** — `B04`/`B05` 주문 작성 흐름을 벗어나면 즉시 `ORDER-11`로 확보를 `RELEASED` 해제하고, 재진입 시 매번 `ORDER-10`으로 신규 확보한다.

| # | 시나리오 | 클라이언트 요청 | 서버·DB 상태 및 재고·한도 변화 | 기한(`expires_at`) 결과 |
| --- | --- | --- | --- | --- |
| 1 | `B03` 수량 선택 → `구매하기` 클릭 (`B04` 진입) | `POST /api/v1/order-reservations` (`ORDER-10`, 새 UUID) | `order_reservations` `HELD` 생성, `sales.held +수량`, `usage.held +수량` | `created_at + 30분` 부여 |
| 2 | `B04` 배송지 → `B05` 주문 확인 이동 | 없음 (세션 상태의 `reservation_id`·배송지 전달) | 기존 `HELD` 유지, 재고·한도 변동 `0` | 최초 30분 기한 유지 |
| 3 | `B05` 주문 확인 → `B04` 배송지 수정 (이전 이동) | 없음 (정상 주문 작성 흐름 내 이동, 배송지 입력 유지) | 기존 `HELD` 유지, 재고·한도 변동 `0` | 최초 30분 기한 유지 |
| 4 | `B04`/`B05` → `B03` 뒤로 가기 또는 수량 변경 | `DELETE /api/v1/order-reservations/{id}` (`ORDER-11`) 즉시 호출 | `HELD → RELEASED`, `sales.held -수량`, `usage.held -수량` 즉시 반환 | 기존 확보 종료(재사용 불가) |
| 5 | 수량 변경 후 `B03`에서 다시 `구매하기` 클릭 | `POST /api/v1/order-reservations` (`ORDER-10`, **새 UUID**) | 새 `HELD` 생성, `sales.held +새 수량`, `usage.held +새 수량` (재고/한도/판매기간 미충족 시 `409` 실패 가능) | 새 확보 시점 기준 30분 부여 (기존 확보 연장이 아닌 신규 경쟁) |
| 6 | `B04`/`B05`에서 앱 내 다른 화면으로 이탈 (탭·홈·목록 등) | 라우터 이탈 가드에서 `ORDER-11` 즉시 호출 | `HELD → RELEASED`, `sales.held -수량`, `usage.held -수량` 즉시 반환 | 기존 확보 종료 |
| 7 | 브라우저 탭 닫기·강제 종료·네트워크 단절 등 비정상 이탈 | `pagehide` 등에서 `keepalive`로 `ORDER-11` best-effort 호출 | 호출 성공 시 즉시 `RELEASED` 반환; 호출 유실 시 `HELD` 잔존 후 **서버 30분 만료 워커**가 `RELEASED` 1회 반환 | 최초 30분 만료 시 자동 해제 |
| 8 | 이탈 후 같은 상품(`B01`/`B03`) 재진입 | 기존 확보 재사용 없음 → 구매 시 `ORDER-10` 신규 호출 | 정상 이탈 후에는 재고·한도 반환 상태에서 신규 확보; 비정상 이탈로 미해제 `HELD`가 남아 한도에 걸리면 `409 MEMBER_LIMIT_EXCEEDED` 반환(잔여 `HELD`는 최초 30분 만료 시 반환) | 신규 확보 성공 시 새 30분; 기존 미해제 건 기한 연장 없음 |
| 9 | `B05`에서 주문 생성 완료 (`ORDER-01`) | `POST /api/v1/orders` (별도 주문 UUID + `reservation_id`) | `order_reservations` `HELD → CONSUMED`, `orders` 생성, `sales.held`/`usage.held` 변동 `0` (0원 `NO_CHARGE`는 `held → sold` 1회) | 확보 `expires_at` 그대로 승계 (**연장 금지**) |
| 10 | 주문 생성 완료 후 `B05` 이탈 (결제창 이동·화면 이탈) | `ORDER-11` 호출하지 않음 (호출 시 `409 RESERVATION_NOT_AVAILABLE`) | 주문(`orders.allocation_state`)이 권위 원본으로 유지, 확보 해제 불가 | 주문 `expires_at` 유지 (`READY` 미시작 만료만 서버 워커가 해제) |

### 4.1 UX 주의사항 (프론트엔드 구현 기준, `#135` 연동)

- `B04`·`B05`에서 `B03` 뒤로 가기 또는 이탈 시 기존 확보가 즉시 해제되어 **재고 보장이 풀리며, 재진입 시 품절·판매 종료로 재확보에 실패할 수 있음**을 화면 안내(이탈 확인 또는 상단 안내)로 명확히 알린다.
- `B04 ↔ B05` 간 이동(주소 검색 취소·이전 단계 이동 포함)은 이탈로 간주하지 않으며, 확보 유지와 함께 입력한 배송지 값을 보존한다.
- 동일 확보를 우회적으로 연장하는 재확보 버튼이나 자동 재시도를 제공하지 않는다.

---

## 5. 유지되는 불변식

- **최초 30분 · 연장 금지**: 확보 생성 시각 기준 30분 고정이며, `ORDER-01` 주문 전환 시 `expires_at`을 그대로 승계한다.
- **주문 1회 전환 · 이중 차감 금지**: 하나의 `order_reservations`는 최대 하나의 `orders`로만 전환되며, 전환 시 `sales.held`/`sale_member_usage.held`를 다시 증가시키지 않는다.
- **UUID 분리**: `ORDER-10` 확보 UUID와 `ORDER-01` 주문 생성 UUID는 별도로 생성한다.
- **만료 안전망**: 클라이언트 이탈 해제 호출이 유실되더라도 서버 만료 워커가 미사용 `HELD`를 최초 30분 경과 시 1회 `RELEASED`로 반환한다. `CONSUMED` 확보는 확보 만료 워커 대상이 아니다.
- **구현·검증 경계**: 본 문서는 계약 확정 문서이며, 백엔드(`#99`, `#114`)·프론트엔드(`#135`) 코드 구현 및 실서버·MySQL 검증 완료를 의미하지 않는다.

---

## 6. 명세 미정 표기 대조 결과

| 출처 | 미정·확인 필요 항목 | 확정 결과 (`#77`) |
| --- | --- | --- |
| `요구사항정의서.pdf` §6 (p.9) | 확보 후 수량 변경·이탈 시 확보 해제/재사용 UX 확정 | §3·§4 확정: `B04`/`B05` 이탈·뒤로 가기 시 `ORDER-11` 즉시 해제, 재진입 시 `ORDER-10` 신규 확보 |
| `기능명세서.pdf` F-19 (p.8) | 확보 후 수량 변경·이탈 시 확보 해제/재사용 UX 별도 정책 확인 | §4 시나리오표 확정 (`B04↔B05` 유지, `B03`/타 화면 이탈 즉시 해제, 기한 연장 금지 유지) |
| `기능명세서.pdf` F-20~21 (p.8) | 선확보·주문 전환·만료 30분·이중 차감 금지 불변식 | §1·§2·§5 전 항목 유지 확인 |
| `ORDER-10 재고 확보.pdf` (p.1~3) | 경로·응답·오류 신규 설계안, 화면 ID, 요구사항 추적 ID | §1 확정: `POST /api/v1/order-reservations`, 양의 정수 문자열 `id`, `400 INVALID_INPUT` 통일, `409 PRODUCT_RESTRICTED` 추가, 화면 `B03`, `REQ-F-026~030, 033` |
| `ORDER-01 주문 생성.pdf` (p.6) | `reservation_id` 실패 HTTP 상태·코드, `PAYMENT_AMOUNT_MISMATCH` HTTP 상태(`409`/`422`) | §2 확정: 비소유/미존재 `404 RESOURCE_NOT_FOUND`, 만료 `409 RESERVATION_EXPIRED`, 사용·해제됨 `409 RESERVATION_NOT_AVAILABLE`, 불일치 `409 RESERVATION_MISMATCH`, 금액 불일치 `422 PAYMENT_AMOUNT_MISMATCH` |
