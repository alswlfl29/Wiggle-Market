-- 꼬물장터 티켓팅 시연용 더미 데이터 (판매자 1명·상품/판매 5건)
-- 기준 스키마: docs/db/schema.sql (DB ver6)
-- 선행 적용: docs/db/seed/0001_meta_reference_data.sql, 0002_category_registration_policy_demo.sql
-- 수동 적용 전용: 로컬·검증 환경에서만 사용하며 애플리케이션이 자동 실행하지 않는다.
-- 정리: docs/db/seed/0003_ticketing_demo_data_cleanup.sql
-- 주의: 더미 판매자(naver_subject 'demo-seller-0001')는 실제 네이버 계정이 아니므로 로그인할 수 없다.
--       구매자는 본인 네이버 계정으로 가입해 사용한다. 이미지(files)·주문·문의는 만들지 않는다.
--       seller_profiles의 *_enc 컬럼은 암호문이 아닌 자리표시 값이다(공개 조회에는 쓰이지 않음).
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+00:00';

START TRANSACTION;

INSERT INTO `members` (`naver_subject`, `name`, `email`, `phone`, `nickname`, `region`)
VALUES ('demo-seller-0001', '데모판매자', 'demo-seller@example.invalid', '01000000001', '꼬물데모샵', '서울특별시 강남구');
SET @seller_id = LAST_INSERT_ID();

INSERT INTO `member_roles` (`member_id`, `role_code`) VALUES (@seller_id, 'SELLER');

INSERT INTO `seller_profiles`
  (`member_id`, `legal_name`, `postal_code`, `road_address_enc`, `display_name`, `introduction`, `customer_phone`)
VALUES
  (@seller_id, '데모판매자', '06236', 'DEMO-PLACEHOLDER', '꼬물데모샵', '시연용 판매자입니다', '0212345678');

-- 상품 5건 (유모차 3 · 카시트 2)
INSERT INTO `products`
  (`seller_id`, `category_id`, `name`, `model_name`, `brand`, `manufacturer`, `manufactured_on`,
   `manufacture_date_precision`, `attribute_values`, `notice_values`, `quality_assurance`,
   `description_doc`, `certification_type`, `certification_number`)
SELECT
  @seller_id, c.id, v.name, v.model_name, '꼬물브랜드', '꼬물제조', '2026-10-01', 'MONTH',
  JSON_OBJECT('folding_type', '원터치', 'max_load_kg', 22),
  JSON_OBJECT(
    'name', v.name, 'model_name', v.model_name, 'manufacturer', '꼬물제조',
    'certification_type', v.certification_type, 'certification_number', v.certification_number,
    'quality_assurance', '구매 후 1년 무상 A/S',
    'size_weight', '80x50x100cm / 8.5kg', 'color', '그레이', 'material', '알루미늄·폴리에스터',
    'usage_range', '0~36개월', 'release_month', '2026-10', 'country_of_origin', '대한민국',
    'safety_precautions', '사용 전 설명서를 반드시 확인하세요.', 'as_contact', '02-1234-5678'),
  '구매 후 1년 무상 A/S를 제공합니다.',
  JSON_OBJECT('type', 'doc', 'content', JSON_ARRAY(
    JSON_OBJECT('type', 'paragraph', 'content', JSON_ARRAY(
      JSON_OBJECT('type', 'text', 'text', CONCAT(v.name, ' 상세 설명입니다. 시연용 더미 데이터입니다.')))),
    JSON_OBJECT('type', 'paragraph', 'content', JSON_ARRAY(
      JSON_OBJECT('type', 'text', 'text', '가볍고 튼튼하며 한 손으로 접을 수 있습니다.'))))),
  v.certification_type, v.certification_number
FROM (
  SELECT 'STROLLER' AS code, '[데모] 가벼운 휴대용 유모차' AS name, 'DEMO-ST-100' AS model_name,
         'SAFETY_CONFIRMATION' AS certification_type, 'DEMO-CF-0001' AS certification_number
  UNION ALL SELECT 'CAR_SEAT', '[데모] 회전형 카시트 (한도 테스트)', 'DEMO-CS-200', 'SAFETY_CERTIFICATION', 'DEMO-CT-0002'
  UNION ALL SELECT 'STROLLER', '[데모] 0원 나눔 유모차 (0원 확정 테스트)', 'DEMO-ST-000', 'SAFETY_CONFIRMATION', 'DEMO-CF-0003'
  UNION ALL SELECT 'CAR_SEAT', '[데모] 품절 카시트', 'DEMO-CS-300', 'SAFETY_CERTIFICATION', 'DEMO-CT-0004'
  UNION ALL SELECT 'CAR_SEAT', '[데모] 판매 예정 카시트', 'DEMO-CS-400', 'SAFETY_CERTIFICATION', 'DEMO-CT-0005'
) v
JOIN `categories` c ON c.code = v.code AND c.parent_id IS NOT NULL;

-- 인증·리콜 확인 결과
INSERT INTO `product_checks`
  (`product_id`, `check_kind`, `result_status`, `match_status`, `restriction_found`, `checked_at`)
SELECT p.id, k.check_kind, 'SUCCESS', k.match_status, k.restriction_found, UTC_TIMESTAMP(6)
FROM `products` p
CROSS JOIN (
  SELECT 'CERTIFICATION' AS check_kind, 'MATCH' AS match_status, 0 AS restriction_found
  UNION ALL SELECT 'RECALL', 'NOT_APPLICABLE', 0
) k
WHERE p.seller_id = @seller_id;

-- 판매 5건: 정상 / 소량·한도 / 0원 / 품절 / 판매 전
INSERT INTO `sales`
  (`seller_id`, `product_id`, `title`, `category_id`, `unit_price`, `supply_quantity`, `per_member_limit`,
   `held_quantity`, `sold_quantity`, `starts_at`, `ends_at`, `delivery_fee`, `dispatch_notice`)
SELECT p.seller_id, p.id, s.title, p.category_id, s.unit_price, s.supply_quantity, s.per_member_limit,
       0, s.sold_quantity,
       UTC_TIMESTAMP(6) + INTERVAL s.start_offset_hours HOUR,
       UTC_TIMESTAMP(6) + INTERVAL 30 DAY,
       s.delivery_fee, '결제 확인 후 영업일 기준 3일 이내 발송합니다.'
FROM `products` p
JOIN (
  SELECT '[데모] 가벼운 휴대용 유모차' AS name, '[데모] 가벼운 휴대용 유모차 특가' AS title,
         150000 AS unit_price, 20 AS supply_quantity, 3 AS per_member_limit, 0 AS sold_quantity,
         -1 AS start_offset_hours, 3000 AS delivery_fee
  UNION ALL SELECT '[데모] 회전형 카시트 (한도 테스트)', '[데모] 회전형 카시트 (재고 3개·1인 2개)', 200000, 3, 2, 0, -1, 3000
  UNION ALL SELECT '[데모] 0원 나눔 유모차 (0원 확정 테스트)', '[데모] 0원 나눔 유모차 (배송비 없음)', 0, 5, 2, 0, -1, 0
  UNION ALL SELECT '[데모] 품절 카시트', '[데모] 품절 카시트', 180000, 2, 1, 2, -1, 3000
  UNION ALL SELECT '[데모] 판매 예정 카시트', '[데모] 판매 예정 카시트 (7일 후 시작)', 220000, 10, 2, 0, 168, 3000
) s ON s.name = p.name
WHERE p.seller_id = @seller_id;

COMMIT;
