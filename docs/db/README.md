# 수동 DB 스키마 및 변경 SQL 관리

기준: DB ver6 (26개 테이블·269개 컬럼, MySQL 8.4 / InnoDB / `utf8mb4_0900_ai_ci` / UTC `DATETIME(6)`). 상세 정책은 [architecture.md §5](../architecture.md#5-핵심-설계-결정), 원본 대조 결과는 [schema-review.md](schema-review.md)를 따릅니다.

## 파일 구성

- `docs/db/schema.sql`: 신규 빈 DB에 적용하는 최신 전체 스키마. DB명·데이터 삭제·seed·운영 이관 SQL을 포함하지 않으며, 상호 FK(`product_questions.answer_id → question_answers.id`)는 두 테이블 생성 뒤 파일 마지막 `ALTER TABLE`로 추가합니다.
- `docs/db/changes/NNNN_<설명>.sql`: 이미 초기화된 기존 DB에 순서대로 적용하는 번호순 변경 SQL (예: `0001_add_example.sql`). 현재 초기 ver6 기준에서는 빈 디렉터리이며, 후속 스키마 변경 시 4자리 번호 오름차순으로 추가합니다.
- `docs/db/seed/NNNN_<설명>.sql`: 로컬·검증 환경에서 필요 시 수동 적용하는 가상 기준 데이터 SQL (`schema.sql`과 분리 관리).
  - `0003_ticketing_demo_data.sql`: 티켓팅 시연용 더미 판매자 1명·상품/판매 5건(정상·한도·0원·품절·판매 예정). 선행: `0001`, `0002`. 다시 넣기 전·정리 시 `0003_ticketing_demo_data_cleanup.sql`을 실행합니다. 더미 판매자는 로그인할 수 없고 이미지·구매자·주문·문의는 만들지 않습니다.

## 적용 순서

1. **신규 빈 DB (`wiggle_market` 테이블 0개)**
   - 최신 `docs/db/schema.sql` 1회만 수동 적용합니다.
   - 예: `mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u <user> -p wiggle_market < docs/db/schema.sql`
2. **기존 DB (이미 스키마가 적용된 환경)**
   - 마지막으로 적용한 번호 다음의 `docs/db/changes/NNNN_*.sql` 파일만 번호 오름차순으로 수동 적용합니다.
   - 이미 적용한 변경 SQL 파일은 수정하지 않고 후속 번호 파일로 보완합니다.
   - 컬럼·제약·인덱스 변경 시 `docs/db/schema.sql`과 관련 명세·코드·테스트를 함께 갱신합니다.

## 운영·검증 원칙

- 애플리케이션은 기동 시 자동 DDL을 실행하지 않으며 Flyway·Liquibase·Testcontainers는 기본 구성에서 사용하지 않습니다.
- 적용 번호·일시·결과는 시크릿(비밀번호·실사용자 데이터)을 제외한 로컬 기록(`docs/db/applied.local.log`, `.gitignore`의 `*.log`로 Git 제외)으로 관리합니다.
