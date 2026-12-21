-- 꼬물장터 검증된 시연 품목 등록 정책 수동 seed (META-02)
-- 기준 스키마: docs/db/schema.sql (DB ver6)
-- 선행 적용: docs/db/seed/0001_meta_reference_data.sql
-- 수동 적용 전용: 애플리케이션 기동 시 자동 실행하지 않으며 schema.sql과 분리한다.
-- 원칙:
--   1. SafetyKorea SAFETY-01 실호출 검증(docs/API/인증리콜/mapping-contract.md §4.1)이 완료된
--      대표 시연 품목(유모차 STROLLER, 카시트 CAR_SEAT)만 등록 정책을 입력한다.
--   2. 나머지 품목은 의도적으로 정책을 비워 policy_ready=false 상태를 유지하며,
--      목록 포함만으로 모든 품목 등록을 허용하거나 가상 예시를 전체 품목 확정 seed로 복제하지 않는다.
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+00:00';

-- ============================================================================
-- 1. 유모차 (STROLLER) — SAFETY_CONFIRMATION, 제조일자 MONTH 단위 시연 품목
-- ============================================================================
INSERT IGNORE INTO `category_product_fields`
  (`category_id`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'model_name' AS field_key, '모델명' AS label, 'TEXT' AS value_type, TRUE AS required, 'model_name' AS source_field, '{"max_length":200}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'manufacturer', '제조사', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 2
  UNION ALL SELECT 'brand', '브랜드', 'TEXT', FALSE, 'brand', '{"max_length":100}', 3
  UNION ALL SELECT 'seller_sku', '품번', 'TEXT', FALSE, 'seller_sku', '{"max_length":100}', 4
  UNION ALL SELECT 'manufactured_on', '제조년월', 'MONTH', FALSE, 'manufactured_on', '{"date_precision":"MONTH"}', 5
  UNION ALL SELECT 'folding_type', '접이 방식', 'SELECT', FALSE, NULL, '{"options":["원터치","양손","우산형","기타"]}', 6
  UNION ALL SELECT 'seat_direction', '좌석 방향', 'SELECT', FALSE, NULL, '{"options":["양대면","정면","기타"]}', 7
  UNION ALL SELECT 'max_load_kg', '권장 최대 하중(kg)', 'NUMBER', FALSE, NULL, '{"min":1,"max":50}', 8
) v
WHERE c.code = 'STROLLER' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'INFANT_GOODS', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', TRUE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'size_weight', '크기·중량', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'color', '색상', 'TEXT', TRUE, NULL, '{"max_length":100}', 8
  UNION ALL SELECT 'material', '재질·혼용률', 'TEXT', TRUE, NULL, '{"max_length":300}', 9
  UNION ALL SELECT 'usage_range', '사용 연령·체중 범위', 'TEXT', TRUE, NULL, '{"max_length":200}', 10
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 11
  UNION ALL SELECT 'importer', '수입자', 'TEXT', FALSE, NULL, '{"max_length":200}', 12
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 13
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 14
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 15
) v
WHERE c.code = 'STROLLER' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT
  c.id,
  'SAFETY_CONFIRMATION',
  TRUE,
  TRUE,
  FALSE,
  FALSE,
  TRUE,
  '해당 제품의 안전확인 신고번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'STROLLER' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 2. 카시트 (CAR_SEAT) — SAFETY_CERTIFICATION, 제조일자 DAY 단위 시연 품목
-- ============================================================================
INSERT IGNORE INTO `category_product_fields`
  (`category_id`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'model_name' AS field_key, '모델명' AS label, 'TEXT' AS value_type, TRUE AS required, 'model_name' AS source_field, '{"max_length":200}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'manufacturer', '제조사', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 2
  UNION ALL SELECT 'brand', '브랜드', 'TEXT', FALSE, 'brand', '{"max_length":100}', 3
  UNION ALL SELECT 'seller_sku', '품번', 'TEXT', FALSE, 'seller_sku', '{"max_length":100}', 4
  UNION ALL SELECT 'manufactured_on', '제조일자', 'DATE', FALSE, 'manufactured_on', '{"date_precision":"DAY"}', 5
  UNION ALL SELECT 'installation_type', '설치 방식', 'SELECT', FALSE, NULL, '{"options":["ISOFIX","안전벨트","ISOFIX·안전벨트 겸용"]}', 6
  UNION ALL SELECT 'rotation_type', '회전 방식', 'SELECT', FALSE, NULL, '{"options":["360도 회전","고정형"]}', 7
  UNION ALL SELECT 'max_weight_kg', '권장 최대 체중(kg)', 'NUMBER', FALSE, NULL, '{"min":1,"max":50}', 8
) v
WHERE c.code = 'CAR_SEAT' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'INFANT_GOODS', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', TRUE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'size_weight', '크기·중량', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'color', '색상', 'TEXT', TRUE, NULL, '{"max_length":100}', 8
  UNION ALL SELECT 'material', '재질·혼용률', 'TEXT', TRUE, NULL, '{"max_length":300}', 9
  UNION ALL SELECT 'usage_range', '사용 연령·체중 범위', 'TEXT', TRUE, NULL, '{"max_length":200}', 10
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 11
  UNION ALL SELECT 'importer', '수입자', 'TEXT', FALSE, NULL, '{"max_length":200}', 12
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 13
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 14
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 15
) v
WHERE c.code = 'CAR_SEAT' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT
  c.id,
  'SAFETY_CERTIFICATION',
  TRUE,
  TRUE,
  FALSE,
  FALSE,
  TRUE,
  '해당 제품의 안전인증번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'CAR_SEAT' AND c.parent_id IS NOT NULL;
