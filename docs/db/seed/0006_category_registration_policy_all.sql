-- 꼬물장터 나머지 16개 품목 등록 정책 수동 seed (META-02)
-- 기준 스키마: docs/db/schema.sql (DB ver6)
-- 선행 적용: docs/db/seed/0001_meta_reference_data.sql, 0002_category_registration_policy_demo.sql
-- 수동 적용 전용: 애플리케이션 기동 시 자동 실행하지 않으며 schema.sql과 분리한다.
-- 대상: 0002에서 등록한 STROLLER(101), CAR_SEAT(102)를 제외한 나머지 16개 하위 품목 전체.
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+00:00';

-- ============================================================================
-- 1. 아기띠·힙시트 (BABY_CARRIER) — SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'carrier_type', '착용 형태', 'SELECT', FALSE, NULL, '{"options":["아기띠","힙시트","힙시트 캐리어","슬링","기타"]}', 6
  UNION ALL SELECT 'max_weight_kg', '권장 최대 체중(kg)', 'NUMBER', FALSE, NULL, '{"min":1,"max":30}', 7
) v
WHERE c.code = 'BABY_CARRIER' AND c.parent_id IS NOT NULL;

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
WHERE c.code = 'BABY_CARRIER' AND c.parent_id IS NOT NULL;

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
  '해당 유아용 캐리어의 안전확인 신고번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'BABY_CARRIER' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 2. 젖병·젖꼭지 (FEEDING_BOTTLE) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'bottle_material', '소재', 'SELECT', FALSE, NULL, '{"options":["PPSU","유리","실리콘","PP","PA","기타"]}', 6
  UNION ALL SELECT 'capacity_ml', '용량(ml)', 'NUMBER', FALSE, NULL, '{"min":10,"max":1000}', 7
) v
WHERE c.code = 'FEEDING_BOTTLE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'INFANT_GOODS', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'size_weight', '크기·용량', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 8
  UNION ALL SELECT 'usage_range', '권장 사용 연령', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '세척·소독 및 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'FEEDING_BOTTLE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '안전확인 대상 품목인 경우 안전확인 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '공급자적합성확인 대상 수유용품은 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'FEEDING_BOTTLE' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 3. 분유포트·소독기 (BOTTLE_STERILIZER) — SAFETY_CERTIFICATION, SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'device_type', '기기 유형', 'SELECT', FALSE, NULL, '{"options":["분유포트","UV 젖병소독기","스팀 젖병소독기","보틀워머","기타"]}', 6
  UNION ALL SELECT 'rated_power_w', '소비전력(W)', 'NUMBER', FALSE, NULL, '{"min":1,"max":5000}', 7
) v
WHERE c.code = 'BOTTLE_STERILIZER' AND c.parent_id IS NOT NULL;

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
  UNION ALL SELECT 'rated_voltage', '정격전압·소비전력', 'TEXT', TRUE, NULL, '{"max_length":200}', 7
  UNION ALL SELECT 'size_weight', '크기·중량', 'TEXT', TRUE, NULL, '{"max_length":300}', 8
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'BOTTLE_STERILIZER' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CERTIFICATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '전기용품 안전인증 번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SAFETY_CONFIRMATION', TRUE, TRUE, FALSE, FALSE, TRUE, '전기용품 안전확인 신고번호와 공식 모델명을 입력하세요.'
) v
WHERE c.code = 'BOTTLE_STERILIZER' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 4. 유아식기·하이체어 (HIGH_CHAIR) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'item_subtype', '품목 세부 유형', 'SELECT', FALSE, NULL, '{"options":["하이체어","부스터 시트","유아식기 세트","흡착식판","수저·포크","기타"]}', 6
  UNION ALL SELECT 'max_load_kg', '권장 최대 하중(kg)', 'NUMBER', FALSE, NULL, '{"min":1,"max":100}', 7
) v
WHERE c.code = 'HIGH_CHAIR' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'INFANT_GOODS', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'size_weight', '크기·중량', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 8
  UNION ALL SELECT 'usage_range', '사용 연령·체중 범위', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'HIGH_CHAIR' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '유아용 의자·하이체어는 안전확인 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '공급자적합성확인 대상 유아식기는 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'HIGH_CHAIR' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 5. 아기침대·매트 (BABY_BED_MAT) — SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'item_subtype', '제품 유형', 'SELECT', FALSE, NULL, '{"options":["원목 아기침대","이동식 아기침대","범퍼침대","폴더매트","롤매트","기타"]}', 6
  UNION ALL SELECT 'dimensions_cm', '규격(가로×세로×높이 cm)', 'TEXT', FALSE, NULL, '{"max_length":100}', 7
) v
WHERE c.code = 'BABY_BED_MAT' AND c.parent_id IS NOT NULL;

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
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 9
  UNION ALL SELECT 'usage_range', '사용 연령·체중 범위', 'TEXT', TRUE, NULL, '{"max_length":200}', 10
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 11
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 12
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 13
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 14
) v
WHERE c.code = 'BABY_BED_MAT' AND c.parent_id IS NOT NULL;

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
  '유아용 침대·매트의 안전확인 신고번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'BABY_BED_MAT' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 6. 유아욕조·목욕용품 (BABY_BATH) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'bath_item_type', '제품 유형', 'SELECT', FALSE, NULL, '{"options":["접이식 욕조","일반 유아욕조","목욕의자·서포트","목욕타월·가운","온도계·소품","기타"]}', 6
) v
WHERE c.code = 'BABY_BATH' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'INFANT_GOODS', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'size_weight', '크기·중량', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 8
  UNION ALL SELECT 'usage_range', '사용 연령', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'BABY_BATH' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '안전확인 대상 유아욕조·목욕용품의 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '공급자적합성확인 대상 목욕용품은 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'BABY_BATH' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 7. 안전문·보호대 (SAFETY_GATE) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'safety_item_type', '제품 유형', 'SELECT', FALSE, NULL, '{"options":["안전문","침대가드","모서리 보호대","콘센트 커버","서랍·문 잠금장치","기타"]}', 6
) v
WHERE c.code = 'SAFETY_GATE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'INFANT_GOODS', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'size_weight', '크기·설치 범위', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 8
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 9
  UNION ALL SELECT 'safety_precautions', '설치·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 10
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 11
) v
WHERE c.code = 'SAFETY_GATE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '안전확인 대상 안전문·보호대의 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '공급자적합성확인 대상 안전용품은 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'SAFETY_GATE' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 8. 신생아·감각완구 (SENSORY_TOY) — SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'toy_subtype', '완구 유형', 'SELECT', FALSE, NULL, '{"options":["모빌","치발기·딸랑이","아기체육관","촉감·사운드북","애착인형","기타"]}', 6
  UNION ALL SELECT 'recommended_age', '권장 사용 연령', 'TEXT', FALSE, NULL, '{"max_length":100}', 7
) v
WHERE c.code = 'SENSORY_TOY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'CHILDREN_TOY', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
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
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 9
  UNION ALL SELECT 'usage_range', '사용 연령', 'TEXT', TRUE, NULL, '{"max_length":200}', 10
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 11
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 12
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 13
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 14
) v
WHERE c.code = 'SENSORY_TOY' AND c.parent_id IS NOT NULL;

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
  '완구 안전확인 신고번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'SENSORY_TOY' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 9. 블록·역할놀이 (BLOCK_ROLEPLAY) — SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'play_subtype', '놀이 유형', 'SELECT', FALSE, NULL, '{"options":["원목·자석 블록","조립 블록","주방·소꿉놀이","병원·공구놀이","퍼즐·교구","기타"]}', 6
  UNION ALL SELECT 'piece_count', '구성 피스 수', 'NUMBER', FALSE, NULL, '{"min":1,"max":10000}', 7
) v
WHERE c.code = 'BLOCK_ROLEPLAY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'CHILDREN_TOY', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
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
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 9
  UNION ALL SELECT 'usage_range', '사용 연령', 'TEXT', TRUE, NULL, '{"max_length":200}', 10
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 11
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 12
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 13
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 14
) v
WHERE c.code = 'BLOCK_ROLEPLAY' AND c.parent_id IS NOT NULL;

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
  '완구 안전확인 신고번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'BLOCK_ROLEPLAY' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 10. 승용완구·킥보드 (RIDE_ON_TOY) — SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'ride_type', '승용 유형', 'SELECT', FALSE, NULL, '{"options":["킥보드","삼륜차","밸런스바이크","어린이 자전거","붕붕카·승용완구","기타"]}', 6
  UNION ALL SELECT 'max_load_kg', '권장 최대 하중(kg)', 'NUMBER', FALSE, NULL, '{"min":1,"max":100}', 7
) v
WHERE c.code = 'RIDE_ON_TOY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'CHILDREN_TOY', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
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
  UNION ALL SELECT 'material', '재질', 'TEXT', TRUE, NULL, '{"max_length":300}', 9
  UNION ALL SELECT 'usage_range', '사용 연령·체중 범위', 'TEXT', TRUE, NULL, '{"max_length":200}', 10
  UNION ALL SELECT 'release_month', '동일모델 출시년월', 'MONTH', TRUE, NULL, '{"date_precision":"MONTH"}', 11
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 12
  UNION ALL SELECT 'safety_precautions', '취급·안전 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 13
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 14
) v
WHERE c.code = 'RIDE_ON_TOY' AND c.parent_id IS NOT NULL;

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
  '승용완구·킥보드·자전거의 안전확인 신고번호와 공식 모델명을 입력하세요.'
FROM `categories` c
WHERE c.code = 'RIDE_ON_TOY' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 11. 유아동 의류 (KIDS_APPAREL) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'apparel_season', '계절', 'SELECT', FALSE, NULL, '{"options":["봄·가을","여름","겨울","사계절"]}', 6
  UNION ALL SELECT 'size_label', '치수(사이즈)', 'TEXT', FALSE, NULL, '{"max_length":100}', 7
) v
WHERE c.code = 'KIDS_APPAREL' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'APPAREL_TEXTILE', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'material', '제품 소재·혼용률', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'color', '색상', 'TEXT', TRUE, NULL, '{"max_length":100}', 8
  UNION ALL SELECT 'size_info', '치수', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'washing_care', '세탁방법 및 취급 시 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'KIDS_APPAREL' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '36개월 미만 유아용 섬유제품은 안전확인 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '만 3세 이상 아동용 섬유제품(공급자적합성확인 대상)은 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'KIDS_APPAREL' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 12. 유아동 신발 (KIDS_SHOES) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'shoe_type', '신발 유형', 'SELECT', FALSE, NULL, '{"options":["보행기화","운동화","샌들·아쿠아슈즈","장화","부츠","실내화","기타"]}', 6
  UNION ALL SELECT 'shoe_size_mm', '사이즈(mm)', 'NUMBER', FALSE, NULL, '{"min":80,"max":260}', 7
) v
WHERE c.code = 'KIDS_SHOES' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'APPAREL_TEXTILE', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'material', '제품 주소재', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'color', '색상', 'TEXT', TRUE, NULL, '{"max_length":100}', 8
  UNION ALL SELECT 'size_info', '치수(발길이 mm)', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '취급 시 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'KIDS_SHOES' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '36개월 미만 유아용 신발은 안전확인 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '만 3세 이상 아동용 신발(공급자적합성확인 대상)은 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'KIDS_SHOES' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 13. 모자·양말·잡화 (KIDS_ACCESSORY) — SAFETY_CONFIRMATION, SUPPLIER_CONFORMITY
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
  UNION ALL SELECT 'accessory_type', '잡화 유형', 'SELECT', FALSE, NULL, '{"options":["모자","양말·타이즈","턱받이·손수건","가방","장갑·목도리","기타"]}', 6
) v
WHERE c.code = 'KIDS_ACCESSORY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'APPAREL_TEXTILE', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'material', '재질·혼용률', 'TEXT', TRUE, NULL, '{"max_length":300}', 7
  UNION ALL SELECT 'color', '색상', 'TEXT', TRUE, NULL, '{"max_length":100}', 8
  UNION ALL SELECT 'size_info', '크기·치수', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '세탁·취급 시 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'KIDS_ACCESSORY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'SAFETY_CONFIRMATION' AS certification_type, TRUE AS number_required, TRUE AS lookup_supported, FALSE AS allow_cert_empty, FALSE AS allow_unsupported, TRUE AS match_required, '36개월 미만 유아용 섬유·잡화는 안전확인 신고번호와 공식 모델명을 입력하세요.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '만 3세 이상 아동용 잡화(공급자적합성확인 대상)는 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'KIDS_ACCESSORY' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 14. 기저귀·물티슈 (DIAPER_WIPE) — SUPPLIER_CONFORMITY, NOT_APPLICABLE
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
  UNION ALL SELECT 'hygiene_type', '제품 유형', 'SELECT', FALSE, NULL, '{"options":["밴드형 기저귀","팬티형 기저귀","수영장 기저귀","아기 물티슈","건티슈","기타"]}', 6
  UNION ALL SELECT 'stage_size', '단계·매수', 'TEXT', FALSE, NULL, '{"max_length":100}', 7
) v
WHERE c.code = 'DIAPER_WIPE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'CHILDREN_PRODUCT', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·신고번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'ingredients_material', '전성분·재질', 'TEXT', TRUE, NULL, '{"max_length":1000}', 7
  UNION ALL SELECT 'quantity_spec', '용량·매수·단계', 'TEXT', TRUE, NULL, '{"max_length":200}', 8
  UNION ALL SELECT 'shelf_life', '사용기한', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '사용 시 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'DIAPER_WIPE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'NOT_APPLICABLE' AS certification_type, FALSE AS number_required, FALSE AS lookup_supported, FALSE AS allow_cert_empty, TRUE AS allow_unsupported, FALSE AS match_required, '위생용품·화장품 분류의 기저귀·물티슈는 KC 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.' AS guidance
  UNION ALL SELECT 'SUPPLIER_CONFORMITY', FALSE, FALSE, FALSE, TRUE, FALSE, '공급자적합성확인 대상 품목은 공식 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
) v
WHERE c.code = 'DIAPER_WIPE' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 15. 체온계·건강관리 (HEALTH_CARE) — NOT_APPLICABLE, SAFETY_CONFIRMATION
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
  UNION ALL SELECT 'health_item_type', '제품 유형', 'SELECT', FALSE, NULL, '{"options":["비접촉 체온계","귀 체온계","콧물흡입기","네블라이저","손톱깎이·케어세트","기타"]}', 6
) v
WHERE c.code = 'HEALTH_CARE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'CHILDREN_PRODUCT', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '인증·허가번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'purpose_of_use', '사용 목적 및 사용 방법', 'TEXT', TRUE, NULL, '{"max_length":1000}', 7
  UNION ALL SELECT 'size_weight', '크기·중량', 'TEXT', TRUE, NULL, '{"max_length":300}', 8
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 9
  UNION ALL SELECT 'safety_precautions', '취급·사용 시 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 10
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 11
) v
WHERE c.code = 'HEALTH_CARE' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT c.id, v.certification_type, v.number_required, v.lookup_supported, v.allow_cert_empty, v.allow_unsupported, v.match_required, v.guidance
FROM `categories` c
JOIN (
  SELECT 'NOT_APPLICABLE' AS certification_type, FALSE AS number_required, FALSE AS lookup_supported, FALSE AS allow_cert_empty, TRUE AS allow_unsupported, FALSE AS match_required, '의료기기·건강관리 용품은 KC 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.' AS guidance
  UNION ALL SELECT 'SAFETY_CONFIRMATION', TRUE, TRUE, FALSE, FALSE, TRUE, 'KC 안전확인 대상 제품인 경우 신고번호와 공식 모델명을 입력하세요.'
) v
WHERE c.code = 'HEALTH_CARE' AND c.parent_id IS NOT NULL;

-- ============================================================================
-- 16. 스킨케어·세제 (SKIN_LAUNDRY) — NOT_APPLICABLE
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
  UNION ALL SELECT 'care_type', '제품 유형', 'SELECT', FALSE, NULL, '{"options":["로션·크림","바스·샴푸","선크림·수딩젤","유아 세탁세제·유연제","젖병세정제","기타"]}', 6
  UNION ALL SELECT 'volume_ml', '용량(ml/g)', 'NUMBER', FALSE, NULL, '{"min":1,"max":10000}', 7
) v
WHERE c.code = 'SKIN_LAUNDRY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_notice_fields`
  (`category_id`, `notice_group_code`, `field_key`, `label`, `value_type`, `required`, `source_field`, `validation_json`, `display_order`)
SELECT c.id, 'CHILDREN_PRODUCT', v.field_key, v.label, v.value_type, v.required, v.source_field, CAST(v.validation_json AS JSON), v.display_order
FROM `categories` c
JOIN (
  SELECT 'name' AS field_key, '품명' AS label, 'TEXT' AS value_type, TRUE AS required, 'name' AS source_field, '{"max_length":100}' AS validation_json, 1 AS display_order
  UNION ALL SELECT 'model_name', '모델명', 'TEXT', TRUE, 'model_name', '{"max_length":200}', 2
  UNION ALL SELECT 'manufacturer', '제조자', 'TEXT', FALSE, 'manufacturer', '{"max_length":200}', 3
  UNION ALL SELECT 'certification_type', '인증 유형', 'TEXT', TRUE, 'certification_type', '{"max_length":80}', 4
  UNION ALL SELECT 'certification_number', '신고·인증번호', 'TEXT', FALSE, 'certification_number', '{"max_length":100}', 5
  UNION ALL SELECT 'quality_assurance', '품질보증·A/S 안내', 'TEXT', TRUE, 'quality_assurance', '{"max_length":2000}', 6
  UNION ALL SELECT 'ingredients', '전성분·주요물질', 'TEXT', TRUE, NULL, '{"max_length":1500}', 7
  UNION ALL SELECT 'volume_spec', '용량·중량', 'TEXT', TRUE, NULL, '{"max_length":200}', 8
  UNION ALL SELECT 'shelf_life', '사용기한·개봉 후 사용기간', 'TEXT', TRUE, NULL, '{"max_length":200}', 9
  UNION ALL SELECT 'country_of_origin', '제조국', 'TEXT', TRUE, NULL, '{"max_length":100}', 10
  UNION ALL SELECT 'safety_precautions', '사용 시 주의사항', 'TEXT', TRUE, NULL, '{"max_length":1000}', 11
  UNION ALL SELECT 'as_contact', 'A/S 책임자·전화번호', 'TEXT', TRUE, NULL, '{"max_length":200}', 12
) v
WHERE c.code = 'SKIN_LAUNDRY' AND c.parent_id IS NOT NULL;

INSERT IGNORE INTO `category_certification_types`
  (`category_id`, `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance`)
SELECT
  c.id,
  'NOT_APPLICABLE',
  FALSE,
  FALSE,
  FALSE,
  TRUE,
  FALSE,
  '화장품·생활화학제품 분류의 스킨케어·세제는 KC 인증번호 조회 없이 리콜 검사 후 등록할 수 있습니다.'
FROM `categories` c
WHERE c.code = 'SKIN_LAUNDRY' AND c.parent_id IS NOT NULL;
