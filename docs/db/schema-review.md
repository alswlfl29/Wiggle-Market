# DB 원본 스키마 확보 및 누락 물리 정의 대조

확인일: 2026-12-19 · 대상 이슈: [#75](https://github.com/alswlfl29/Wiggle-Market/issues/75).

[데이터베이스 설계도.pdf](../%EB%8D%B0%EC%9D%B4%ED%84%B0%EB%B2%A0%EC%9D%B4%EC%8A%A4%20%EC%84%A4%EA%B3%84%EB%8F%84.pdf) 서두·1.1절·4절·7절 및 마지막 페이지 링크에서 참조하는 Notion 원본 [schema.sql](https://app.notion.com/p/schema-sql-437599fcb5db817f8413ce7e5259ef01)을 확보해 [docs/db/schema.sql](schema.sql)에 원문 그대로 반영하고, PDF 29개 테이블·누락 컬럼·CHECK·FK·인덱스를 대조했다.

- **확보 상태:** 공개 접근 가능(HTTP 200, 비로그인 열람). 단일 SQL 코드 블록(44,923자) 원문 전체를 무수정 확보했다.
- **범위 경계:** 이 문서는 원본 확보와 설계 문서 대조 기록이다. 로컬 MySQL 8.4 DDL 적용·제약 검증과 `docs/db/changes/` 수동 변경 SQL 관리는 후속 이슈 [#84](https://github.com/alswlfl29/Wiggle-Market/issues/84)에서 수행한다. 원본 변경은 자동 동기화하지 않는다.

## 1. 전체 수량 대조 요약

| 항목 | PDF 기준 (p.1 · §1.1 · §7) | 확보 원본 (`docs/db/schema.sql`) | 판정 |
| --- | --- | --- | --- |
| 엔진·문자셋·시각 | MySQL 8.4 · InnoDB · `utf8mb4` · UTC `DATETIME(6)` | 동일 (`utf8mb4_0900_ai_ci`, `time_zone = '+00:00'`, strict `sql_mode`) | 일치 |
| 테이블 수 | 29개 (§1.1 6개 영역) | 29개 (`CREATE TABLE` 29건) | 일치 |
| 총 컬럼 수 | 308개 (p.1) | 308개 | 일치 |
| PDF §4 컬럼표 기재 테이블 | 25개 (4개 테이블 전체 누락) | 29개 전체 정의 | 원본으로 보완 |
| PDF §4 일부 컬럼 누락 테이블 | 2개 (`seller_profiles`, `reports`) | 2개 모두 전체 컬럼·제약 정의 | 원본으로 보완 |
| UNIQUE / 보조 INDEX | §7(p.29) 기준 (`order_reservations`·`orders.reservation_id` 미기재) | UNIQUE 32개 / 보조 INDEX 34개 | 원본으로 보완 |
| FK / CHECK 제약 | §7.1 상호 FK 1건 `ALTER` 후행 추가 | FK 57개(`CREATE` 56 + `ALTER` 1) / CHECK 132개 | 생성 순서 위반 0건 |

## 2. PDF §4에서 전체 누락된 4개 테이블 물리 정의

PDF §1.1과 ERD에는 포함되나 §4 컬럼표가 생략된 4개 테이블의 정확한 물리 정의를 원본 [schema.sql](schema.sql)에서 확인했다.

### 2.1 `order_reservations` (11컬럼 · UQ 2 · IX 3 · FK 2 · CHECK 6)

- **컬럼:**
  - `id` `BIGINT UNSIGNED NOT NULL AUTO_INCREMENT` (PK)
  - `buyer_id` `BIGINT UNSIGNED NOT NULL` (FK → `members.id`)
  - `sale_id` `BIGINT UNSIGNED NOT NULL` (FK → `sales.id`)
  - `quantity` `INT UNSIGNED NOT NULL`
  - `client_request_id` `CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL`
  - `state` `VARCHAR(16) NOT NULL`
  - `expires_at` `DATETIME(6) NOT NULL`
  - `consumed_at` `DATETIME(6) NULL`
  - `released_at` `DATETIME(6) NULL`
  - `created_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)`
  - `updated_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)`
- **키·인덱스:**
  - `uq_order_reservations_1 (buyer_id, client_request_id)`
  - `uq_order_reservations_2 (id, buyer_id, sale_id, quantity)` — `orders.fk_orders_3` 복합 FK 대상
  - `ix_order_reservations_1 (state, expires_at, id)`
  - `ix_order_reservations_2 (sale_id, state, id)`
  - `ix_order_reservations_3 (buyer_id, sale_id, state, id)`
- **CHECK:**
  - `ck_order_reservations_1`: `state IN ('HELD', 'CONSUMED', 'RELEASED')`
  - `ck_order_reservations_2`: `quantity BETWEEN 1 AND 100`
  - `ck_order_reservations_3`: `expires_at = created_at + INTERVAL 30 MINUTE`
  - `ck_order_reservations_4`: `HELD` → `consumed_at`/`released_at` 모두 NULL, `CONSUMED` → `consumed_at` NOT NULL·`released_at` NULL, `RELEASED` → `consumed_at` NULL·`released_at` NOT NULL
  - `ck_order_reservations_5`: `consumed_at IS NULL OR (consumed_at >= created_at AND consumed_at < expires_at)`
  - `ck_order_reservations_6`: `released_at IS NULL OR released_at >= created_at`

### 2.2 `member_tokens` (7컬럼 · IX 1 · FK 1 · CHECK 2)

- **컬럼:**
  - `jti` `CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL` (PK, 자동 증가 없음)
  - `member_id` `BIGINT UNSIGNED NOT NULL` (FK → `members.id`)
  - `issued_at` `DATETIME(6) NOT NULL`
  - `expires_at` `DATETIME(6) NOT NULL`
  - `revoked_at` `DATETIME(6) NULL`
  - `created_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)`
  - `updated_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)`
- **키·인덱스:** `ix_member_tokens_1 (member_id, revoked_at, expires_at)`
- **CHECK:**
  - `ck_member_tokens_1`: `expires_at > issued_at`
  - `ck_member_tokens_2`: `revoked_at IS NULL OR revoked_at >= issued_at`

### 2.3 `seller_review_logs` (9컬럼 · IX 1 · FK 2 · CHECK 3)

- **컬럼:**
  - `id` `BIGINT UNSIGNED NOT NULL AUTO_INCREMENT` (PK)
  - `seller_id` `BIGINT UNSIGNED NOT NULL` (FK → `seller_profiles.member_id`)
  - `actor_id` `BIGINT UNSIGNED NOT NULL` (FK → `members.id`)
  - `event_type` `VARCHAR(24) NOT NULL`
  - `previous_status` `VARCHAR(16) NOT NULL`
  - `new_status` `VARCHAR(16) NOT NULL`
  - `note` `VARCHAR(2000) NULL`
  - `created_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)`
  - `updated_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)`
- **키·인덱스:** `ix_seller_review_logs_1 (seller_id, created_at, id)`
- **CHECK:**
  - `ck_seller_review_logs_1`: `previous_status IN ('NEEDS_REVIEW', 'REVIEWED')`
  - `ck_seller_review_logs_2`: `new_status IN ('NEEDS_REVIEW', 'REVIEWED')`
  - `ck_seller_review_logs_3`: `event_type IN ('ADMIN_REVIEW', 'PROFILE_CHANGED')`

### 2.4 `report_processing_logs` (8컬럼 · IX 1 · FK 2 · CHECK 2)

- **컬럼:**
  - `id` `BIGINT UNSIGNED NOT NULL AUTO_INCREMENT` (PK)
  - `report_id` `BIGINT UNSIGNED NOT NULL` (FK → `reports.id`)
  - `actor_id` `BIGINT UNSIGNED NOT NULL` (FK → `members.id`)
  - `previous_status` `VARCHAR(16) NOT NULL`
  - `new_status` `VARCHAR(16) NOT NULL`
  - `note` `VARCHAR(2000) NULL`
  - `created_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)`
  - `updated_at` `DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)`
- **키·인덱스:** `ix_report_processing_logs_1 (report_id, created_at, id)`
- **CHECK:**
  - `ck_report_processing_logs_1`: `previous_status IN ('RECEIVED', 'REVIEWING', 'RESOLVED')`
  - `ck_report_processing_logs_2`: `new_status IN ('RECEIVED', 'REVIEWING', 'RESOLVED')`

## 3. PDF §4 컬럼표에서 일부 컬럼·제약이 누락된 2개 테이블

원본 `schema.sql` 헤더 주석(`Supplemental definitions`)에 명시된 보완 항목과 일치한다.

### 3.1 `seller_profiles` (PDF p.6 12컬럼 → 원본 22컬럼, 10컬럼 보완)

- **보완 컬럼:**
  - `seller_type` `VARCHAR(16) NOT NULL`
  - `business_name` `VARCHAR(100) NULL`
  - `business_number` `CHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL`
  - `contact_name` `VARCHAR(100) NOT NULL`
  - `contact_phone` `VARCHAR(11) NOT NULL`
  - `contact_email` `VARCHAR(320) NOT NULL`
  - `review_status` `VARCHAR(16) NOT NULL DEFAULT 'NEEDS_REVIEW'`
  - `review_note` `VARCHAR(2000) NULL`
  - `reviewed_by` `BIGINT UNSIGNED NULL` (FK `fk_seller_profiles_2` → `members.id`)
  - `reviewed_at` `DATETIME(6) NULL`
- **관련 CHECK:**
  - `ck_seller_profiles_1`: `seller_type IN ('PERSONAL', 'BUSINESS')`
  - `ck_seller_profiles_5`: `CHAR_LENGTH(TRIM(contact_name)) BETWEEN 1 AND 100`
  - `ck_seller_profiles_6`: `review_status IN ('NEEDS_REVIEW', 'REVIEWED')`
  - `ck_seller_profiles_7`: `PERSONAL`이면 `birth_date_enc` 필수·사업자 2컬럼 NULL, `BUSINESS`면 `birth_date_enc` NULL·사업자 2컬럼 필수
  - `ck_seller_profiles_8`: `business_number IS NULL OR business_number REGEXP '^[0-9]{10}$'`
  - `ck_seller_profiles_11`: `contact_phone REGEXP '^[0-9]{9,11}$'`
  - `ck_seller_profiles_13`: `reviewed_by`와 `reviewed_at`의 동시 NULL 또는 동시 NOT NULL

### 3.2 `reports` (PDF p.23 9컬럼 → 원본 14컬럼, 5컬럼 보완)

- **보완 컬럼:**
  - `sale_id` `BIGINT UNSIGNED NULL` (FK `fk_reports_4` → `sales.id`, `uq_reports_2 (reporter_id, sale_id)`)
  - `status` `VARCHAR(16) NOT NULL DEFAULT 'RECEIVED'`
  - `processing_note` `VARCHAR(2000) NULL`
  - `processed_by` `BIGINT UNSIGNED NULL` (FK `fk_reports_6` → `members.id`)
  - `processed_at` `DATETIME(6) NULL`
- **관련 CHECK:**
  - `ck_reports_2`: `status IN ('RECEIVED', 'REVIEWING', 'RESOLVED')`
  - `ck_reports_4`: 거래글 신고(`trade_post_id` NOT NULL · `sale_id` NULL) 또는 판매글 신고(`trade_post_id` NULL · `sale_id` NOT NULL · `conversation_id` NULL) XOR
  - `ck_reports_6`: `processed_by`와 `processed_at`의 동시 NULL 또는 동시 NOT NULL
  - `ck_reports_7`: `status <> 'RESOLVED' OR (processed_by IS NOT NULL AND processed_at IS NOT NULL)`

## 4. §7 인덱스·FK 생성 순서 및 물리 특이사항 확인

- **§7(p.29) 미기재 인덱스 확인:** `order_reservations`의 5개 키(`uq_order_reservations_1`, `uq_order_reservations_2`, `ix_order_reservations_1~3`)와 `orders`의 `uq_orders_4 (reservation_id)`가 원본에 정의되어 있다.
- **FK 생성 순서:** `CREATE TABLE` 29건 내부의 FK 56건은 모두 선행 생성된 테이블만 참조하며 순서 위반이 없다. 상호 참조인 `product_questions.answer_id → question_answers.id`는 PDF §7.1과 동일하게 파일 말미 `ALTER TABLE`(`fk_product_questions_current_answer`)로 후행 추가한다.
- **`updated_at` 자동 갱신 예외:** PDF §2(p.3)·p.23 규칙대로 `product_questions.updated_at`만 `ON UPDATE CURRENT_TIMESTAMP(6)`가 없고, 나머지 28개 테이블은 모두 자동 갱신을 사용한다.
- **문자셋 차이 기록(무수정 보존):** `orders.postal_code`는 `CHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL`인 반면 `seller_profiles.postal_code`는 `CHAR(5) NOT NULL`(테이블 기본 `utf8mb4_0900_ai_ci`)로 정의되어 있다. 원본 DDL을 임의 수정하지 않고 그대로 유지한다.

## 5. 29개 테이블 전체 대조표

| 순서 | 테이블 | 영역 (§1.1) | 컬럼 | UQ | IX | FK | CHECK | PDF §4 기재 |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | --- |
| 1 | `regions` | 지역·분류·입력 정책 | 7 | 1 | 1 | 1 | 2 | 기재 |
| 2 | `categories` | 지역·분류·입력 정책 | 7 | 1 | 1 | 1 | 0 | 기재 |
| 3 | `members` | 회원·업체·인증 | 10 | 4 | 0 | 0 | 5 | 기재 |
| 4 | `member_roles` | 회원·업체·인증 | 4 | 0 | 0 | 1 | 1 | 기재 |
| 5 | `seller_profiles` | 회원·업체·인증 | 22 | 0 | 2 | 2 | 13 | 일부 누락(10컬럼 보완) |
| 6 | `seller_review_logs` | 회원·업체·인증 | 9 | 0 | 1 | 2 | 3 | **전체 누락** |
| 7 | `member_tokens` | 회원·업체·인증 | 7 | 0 | 1 | 1 | 2 | **전체 누락** |
| 8 | `category_product_fields` | 지역·분류·입력 정책 | 11 | 2 | 1 | 1 | 5 | 기재 |
| 9 | `category_notice_fields` | 지역·분류·입력 정책 | 12 | 1 | 1 | 1 | 5 | 기재 |
| 10 | `category_certification_types` | 지역·분류·입력 정책 | 10 | 0 | 0 | 1 | 6 | 기재 |
| 11 | `files` | 파일·개인 거래·쪽지 | 8 | 1 | 1 | 1 | 3 | 기재 |
| 12 | `trade_posts` | 파일·개인 거래·쪽지 | 13 | 0 | 4 | 3 | 6 | 기재 |
| 13 | `trade_post_images` | 파일·개인 거래·쪽지 | 5 | 1 | 0 | 2 | 1 | 기재 |
| 14 | `trade_reservations` | 파일·개인 거래·쪽지 | 9 | 1 | 1 | 3 | 3 | 기재 |
| 15 | `conversations` | 파일·개인 거래·쪽지 | 9 | 1 | 1 | 2 | 1 | 기재 |
| 16 | `messages` | 파일·개인 거래·쪽지 | 11 | 3 | 1 | 3 | 5 | 기재 |
| 17 | `products` | 상품·이미지·검사 | 20 | 1 | 1 | 3 | 11 | 기재 |
| 18 | `product_images` | 상품·이미지·검사 | 5 | 1 | 0 | 2 | 1 | 기재 |
| 19 | `product_description_images` | 상품·이미지·검사 | 4 | 0 | 0 | 2 | 0 | 기재 |
| 20 | `product_checks` | 상품·이미지·검사 | 9 | 0 | 0 | 1 | 7 | 기재 |
| 21 | `sales` | 판매·주문·결제 | 17 | 2 | 3 | 3 | 9 | 기재 |
| 22 | `sale_member_usage` | 판매·주문·결제 | 6 | 0 | 0 | 2 | 0 | 기재 |
| 23 | `order_reservations` | 판매·주문·결제 | 11 | 2 | 3 | 2 | 6 | **전체 누락** |
| 24 | `orders` | 판매·주문·결제 | 29 | 4 | 3 | 3 | 20 | 기재 |
| 25 | `payment_operations` | 판매·주문·결제 | 15 | 3 | 2 | 1 | 6 | 기재 |
| 26 | `product_questions` | 비공개 Q&A·신고 | 9 | 1 | 2 | 2 (+1 ALTER) | 1 | 기재 |
| 27 | `question_answers` | 비공개 Q&A·신고 | 7 | 0 | 1 | 2 | 1 | 기재 |
| 28 | `reports` | 비공개 Q&A·신고 | 14 | 2 | 2 | 6 | 7 | 일부 누락(5컬럼 보완) |
| 29 | `report_processing_logs` | 비공개 Q&A·신고 | 8 | 0 | 1 | 2 | 2 | **전체 누락** |
| **합계** | **29개 테이블** | **6개 영역** | **308** | **32** | **34** | **57** | **132** | **4개 전체·2개 일부 보완** |
