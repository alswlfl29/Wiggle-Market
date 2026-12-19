# DB ver6 원본 스키마 확보 및 물리 정의 대조

확인일: 2026-12-19 · 대상 이슈: [#75](https://github.com/alswlfl29/Wiggle-Market/issues/75).

[데이터베이스 설계도.pdf](../데이터베이스%20설계도.pdf)의 ver6 서두·§1.1·§4·§7과 [Notion DB ver6](https://app.notion.com/p/43b599fcb5db8134a6dbeb846125d25b), 하위 [schema.sql · DB ver6](https://app.notion.com/p/43b599fcb5db81bdbadec83d5c95e8c8)을 [로컬 schema.sql](schema.sql)과 대조했다. 현재 Notion SQL 코드 블록과 로컬 SQL은 끝 개행을 제외한 전체 내용이 일치한다. PDF는 사용자가 갱신한 파일이며 이번 검토에서 수정하지 않았다.

## 1. 기준과 범위

- 현재 기준은 ver6의 **26개 테이블·269개 컬럼**과 [확정 변경](../decisions.md#db-ver6--2026-12-19)이다. 과거 ver5의 누락 보완 구조를 현재 SQL에 다시 추가하지 않는다.
- ver5 원문 맨 아래에 ver6 하위 페이지가 있고, 현재 SQL은 ver6 하위 페이지를 사용한다. 기존 ver5 본문과 기존 SQL은 과거 참고다.
- 이 이슈는 원본 확보·설계 대조까지다. 실제 MySQL DDL 적용·허용/거부 사례·업무 동작 검증과 수동 변경 SQL 관리는 후속 [#84](https://github.com/alswlfl29/Wiggle-Market/issues/84) 범위다. 기존 DB 삭제·이관과 서버/API 계약 수정은 수행하지 않았다.

## 2. 전체 대조 결과

| 항목 | ver6 설계와 현재 SQL | 결과 |
| --- | --- | --- |
| 엔진·문자·시각 | MySQL 8.4 · InnoDB · utf8mb4_0900_ai_ci · UTC DATETIME(6) | 일치 |
| 테이블·컬럼 | 26개·269개, PDF §4에 전체 컬럼표 존재 | 일치 |
| 선확보 | order_reservations 11개 컬럼, orders.reservation_id 연결 유지 | 일치 |
| 업체·신고 | seller_profiles 12개, reports 9개 컬럼 | 일치 |
| UNIQUE / 명시적 보조 INDEX | 31개 / 30개, PK와 MySQL 자동 FK 인덱스는 제외 | SQL 집계 |
| FK / CHECK | 49개(CREATE 48 + ALTER 1) / 114개 | 참조 누락·생성 순서 위반 0건 |
| 컬럼 타입·NULL | Notion ver6 컬럼표와 SQL 대조 | 일치 |
| ERD | ver6 관계도의 테이블·표시 속성과 SQL 대조 | 없는 테이블·컬럼 참조 0건 |

## 3. 유지·제거한 물리 정의

### 주문 전 선확보

PDF p.20의 order_reservations는 id·buyer_id·sale_id·quantity·client_request_id·state·expires_at·consumed_at·released_at·created_at·updated_at의 11개 컬럼이다.

- PK(id), UNIQUE(buyer_id,client_request_id), UNIQUE(id,buyer_id,sale_id,quantity).
- orders.reservation_id는 NOT NULL UNIQUE이며 확보 번호·구매자·판매·수량 복합 FK를 참조한다.
- state는 HELD / CONSUMED / RELEASED, expires_at은 created_at+30분. 상태별 consumed_at/released_at 조합과 시각 범위를 CHECK한다.
- 주문 전환과 CONSUMED 변경은 같은 트랜잭션이다. 전환 시 재고를 다시 차감하거나 기한을 연장하지 않는다. 집계는 HELD 확보+HELD/SOLD 주문이며 CONSUMED는 중복 합산하지 않는다. 상태 전이·주문 존재·행간 기한·집계는 서버 검증이다.

### 수정된 컬럼표에 따른 제거

- member_tokens·seller_review_logs·report_processing_logs 3개 테이블을 제거했다.
- seller_profiles의 seller_type·business_name·business_number·contact_name·contact_phone·contact_email·review_status·review_note·reviewed_by·reviewed_at 10개 컬럼과 종속 CHECK·FK·인덱스를 제거했다. birth_date_enc는 NULL을 허용하며 유형별 필수 CHECK는 없다.
- reports의 sale_id·status·processing_note·processed_by·processed_at 5개 컬럼과 판매글/처리 상태 관련 CHECK·FK·인덱스를 제거했다. 관리자 접수순 조회 인덱스는 (created_at,id)다.
- 업체 등록정보 조회와 개인 거래 신고 접수·조회는 유지한다. 업체 확인·사업자/담당자·판매글 신고·신고 처리·관리 이력 기능은 제외한다.
- reports.trade_post_id는 컬럼표대로 NULL을 허용한다. 현재 신규 접수에서는 서버가 거래글 연결을 필수로 검사하고, 대화 참여자·실제 상대를 검증한다. DB의 UNIQUE(reporter_id,trade_post_id,reported_member_id)만으로 NULL 우회를 막았다고 간주하지 않는다.

## 4. 26개 테이블 물리 정의 집계

PDF 페이지는 해당 컬럼표 시작 페이지다. FK 수에는 product_questions의 후행 ALTER 1개를 포함한다. IX는 SQL에 명시한 보조 KEY만 센다.

| 테이블 | PDF 페이지 | 컬럼 | UQ | IX | FK | CHECK |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `regions` | 6 | 7 | 1 | 1 | 1 | 2 |
| `categories` | 7 | 7 | 1 | 1 | 1 | 0 |
| `members` | 5 | 10 | 4 | 0 | 0 | 5 |
| `member_roles` | 6 | 4 | 0 | 0 | 1 | 1 |
| `seller_profiles` | 6 | 12 | 0 | 1 | 1 | 6 |
| `category_product_fields` | 7 | 11 | 2 | 1 | 1 | 5 |
| `category_notice_fields` | 9 | 12 | 1 | 1 | 1 | 5 |
| `category_certification_types` | 11 | 10 | 0 | 0 | 1 | 6 |
| `files` | 13 | 8 | 1 | 1 | 1 | 3 |
| `trade_posts` | 13 | 13 | 0 | 4 | 3 | 6 |
| `trade_post_images` | 14 | 5 | 1 | 0 | 2 | 1 |
| `trade_reservations` | 14 | 9 | 1 | 1 | 3 | 3 |
| `conversations` | 15 | 9 | 1 | 1 | 2 | 1 |
| `messages` | 15 | 11 | 3 | 1 | 3 | 5 |
| `products` | 16 | 20 | 1 | 1 | 3 | 11 |
| `product_images` | 17 | 5 | 1 | 0 | 2 | 1 |
| `product_description_images` | 17 | 4 | 0 | 0 | 2 | 0 |
| `product_checks` | 18 | 9 | 0 | 0 | 1 | 7 |
| `sales` | 19 | 17 | 2 | 3 | 3 | 9 |
| `sale_member_usage` | 19 | 6 | 0 | 0 | 2 | 0 |
| `order_reservations` | 20 | 11 | 2 | 3 | 2 | 6 |
| `orders` | 20 | 29 | 4 | 3 | 3 | 20 |
| `payment_operations` | 22 | 15 | 3 | 2 | 1 | 6 |
| `product_questions` | 23 | 9 | 1 | 2 | 3 | 1 |
| `question_answers` | 23 | 7 | 0 | 1 | 2 | 1 |
| `reports` | 24 | 9 | 1 | 2 | 4 | 3 |
| **합계** | | **269** | **31** | **30** | **49** | **114** |

## 5. 검증과 남은 경계

- 로컬 Poppler `pdftotext -layout`으로 PDF를 추출해 §4의 26개 테이블·269개 컬럼명과 SQL을 대조했다. p.20 선확보 컬럼표는 PNG 렌더로도 확인했다.
- Python 3 정적 대조로 Notion 컬럼표/SQL의 컬럼·타입·NULL, 로컬 제약 참조, FK 대상·타입·UNIQUE·CREATE 순서, ERD 테이블·속성 참조를 확인했다. SQL에 데이터 삭제·seed가 없음을 확인했다.
- 상호 FK인 product_questions.answer_id → question_answers.id는 두 테이블 생성 뒤 ALTER로 추가한다. product_questions.updated_at만 자동 ON UPDATE가 없으며 질문 수정·삭제 시 서버가 갱신한다.
- orders.postal_code는 ascii_bin, seller_profiles.postal_code는 테이블 기본 utf8mb4_0900_ai_ci다. 서로 FK로 연결하지 않으며 각 원본 정의를 유지한다.
- 실제 MySQL 실행·CHECK/UNIQUE 거부 동작·동시성·외부 API 연동은 미실행이다. 별도 테스트 DB 생성·기존 데이터 변경 없이 검토했다.
