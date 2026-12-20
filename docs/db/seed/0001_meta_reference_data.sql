-- 꼬물장터 검증용 가상 기준 데이터 (META-01 카테고리 · META-03/04 지역)
-- 기준 스키마: docs/db/schema.sql (DB ver6)
-- 수동 적용 전용: 애플리케이션 기동 시 자동 실행하지 않으며 schema.sql과 분리한다.
-- 목적: 6대분류->품목 2단계, 시도/시군구/동 계층, 동이 없는 시군구 fallback, 하위 지역 탐색 검증.
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+00:00';

-- 1. 6대분류 (parent_id IS NULL)
INSERT IGNORE INTO `categories` (`id`, `parent_id`, `code`, `name`, `display_order`) VALUES
  (1, NULL, 'MOBILITY', '외출·이동', 1),
  (2, NULL, 'FEEDING', '수유·이유식', 2),
  (3, NULL, 'LIVING', '침구·가구·생활', 3),
  (4, NULL, 'PLAY', '완구·교구', 4),
  (5, NULL, 'CLOTHING', '의류·잡화', 5),
  (6, NULL, 'HYGIENE', '위생·케어', 6);

-- 2. 품목 2단계 (parent_id -> 6대분류)
INSERT IGNORE INTO `categories` (`id`, `parent_id`, `code`, `name`, `display_order`) VALUES
  (101, 1, 'STROLLER', '유모차', 1),
  (102, 1, 'CAR_SEAT', '카시트', 2),
  (103, 1, 'BABY_CARRIER', '아기띠·힙시트', 3),
  (201, 2, 'FEEDING_BOTTLE', '젖병·젖꼭지', 1),
  (202, 2, 'BOTTLE_STERILIZER', '분유포트·소독기', 2),
  (203, 2, 'HIGH_CHAIR', '유아식기·하이체어', 3),
  (301, 3, 'BABY_BED_MAT', '아기침대·매트', 1),
  (302, 3, 'BABY_BATH', '유아욕조·목욕용품', 2),
  (303, 3, 'SAFETY_GATE', '안전문·보호대', 3),
  (401, 4, 'SENSORY_TOY', '신생아·감각완구', 1),
  (402, 4, 'BLOCK_ROLEPLAY', '블록·역할놀이', 2),
  (403, 4, 'RIDE_ON_TOY', '승용완구·킥보드', 3),
  (501, 5, 'KIDS_APPAREL', '유아동 의류', 1),
  (502, 5, 'KIDS_SHOES', '유아동 신발', 2),
  (503, 5, 'KIDS_ACCESSORY', '모자·양말·잡화', 3),
  (601, 6, 'DIAPER_WIPE', '기저귀·물티슈', 1),
  (602, 6, 'HEALTH_CARE', '체온계·건강관리', 2),
  (603, 6, 'SKIN_LAUNDRY', '스킨케어·세제', 3);

-- 3. 지역 계층 (SIDO -> SIGUNGU -> DONG, 동이 없는 SIGUNGU fallback 포함)
INSERT IGNORE INTO `regions` (`id`, `parent_id`, `code`, `name`, `level`) VALUES
  -- 최상위 시·도 (SIDO)
  (1, NULL, '1100000000', '서울특별시', 'SIDO'),
  (2, NULL, '4100000000', '경기도', 'SIDO'),
  (3, NULL, '3600000000', '세종특별자치시', 'SIDO'),
  -- 시·군·구 (SIGUNGU)
  (110, 1, '1168000000', '강남구', 'SIGUNGU'),
  (120, 1, '1165000000', '서초구', 'SIGUNGU'),
  (210, 2, '4113500000', '성남시 분당구', 'SIGUNGU'),
  (310, 3, '3611000000', '세종특별자치시', 'SIGUNGU'),
  -- 동 (DONG) — id=310(세종특별자치시)은 하위 동 없는 시군구 fallback 검증용으로 비워 둔다
  (1101, 110, '1168010100', '역삼동', 'DONG'),
  (1102, 110, '1168010500', '삼성동', 'DONG'),
  (1201, 120, '1165010800', '서초동', 'DONG'),
  (2101, 210, '4113510300', '정자동', 'DONG'),
  (2102, 210, '4113510800', '판교동', 'DONG');
