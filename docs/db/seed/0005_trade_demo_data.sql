-- 개인 거래(나눔·중고) 로컬 테스트용 더미 회원(3명) 및 거래글(8건) (idempotent)
-- 선행: 0001_meta_reference_data.sql, 0004_seoul_regions_seed.sql

START TRANSACTION;

INSERT IGNORE INTO members (naver_subject, name, email, phone, nickname, region, profile_image_url) VALUES
  ('dummy_naver_m1', '더미회원1', 'dummy1@example.invalid', '01090001001', '더미닉네임1', '역삼동', NULL),
  ('dummy_naver_m2', '더미회원2', 'dummy2@example.invalid', '01090001002', '더미닉네임2', '서초동', NULL),
  ('dummy_naver_m3', '더미회원3', 'dummy3@example.invalid', '01090001003', '더미닉네임3', '잠실동', NULL);

INSERT IGNORE INTO member_roles (member_id, role_code)
SELECT id, 'MEMBER' FROM members WHERE naver_subject IN ('dummy_naver_m1', 'dummy_naver_m2', 'dummy_naver_m3');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 101, r.id, 'USED', '부가부 버터플라이 휴대용 유모차 (깨끗해요)', '실사용 6개월 정도이고 실내 보관했습니다. 레인커버랑 범퍼바 함께 드려요. 직거래 선호합니다.', 380000, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m1' AND r.code = '1168010100'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '부가부 버터플라이 휴대용 유모차 (깨끗해요)');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 201, r.id, 'GIVEAWAY', '헤겐 젖병 150ml 3개 나눔합니다', '아기가 다른 젖병만 물어서 거의 새것입니다. 젖꼭지는 위생상 제외하고 본체만 나눔해요.', 0, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m1' AND r.code = '1168010100'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '헤겐 젖병 150ml 3개 나눔합니다');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 102, r.id, 'USED', '브라이텍스 회전형 카시트 (무사고)', '신생아 이너시트 포함되어 있고 세탁 완료했습니다. 서초역 근처 직거래 가능합니다.', 210000, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m2' AND r.code = '1165010800'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '브라이텍스 회전형 카시트 (무사고)');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 302, r.id, 'GIVEAWAY', '슈너글 아기욕조 + 스탠드 무료나눔', '둘째까지 잘 쓰고 정리합니다. 물때 없이 깨끗하게 닦아뒀어요. 문고리 거래 가능합니다.', 0, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m2' AND r.code = '1165010700'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '슈너글 아기욕조 + 스탠드 무료나눔');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 202, r.id, 'USED', '유팡 플러스 LED 젖병소독기 화이트', '작동 잘 되고 UV 램프 최근에 교체했습니다. 내부 선반 2개 모두 있어요.', 95000, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m3' AND r.code = '1171010100'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '유팡 플러스 LED 젖병소독기 화이트');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 103, r.id, 'USED', '에르고베이비 옴니 브리즈 아기띠', '메쉬 소재라 여름에도 시원해요. 침받이 새것 2세트 같이 드립니다.', 75000, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m3' AND r.code = '1144012200'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '에르고베이비 옴니 브리즈 아기띠');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 401, r.id, 'GIVEAWAY', '타이니러브 모빌 흑백·컬러 인형 풀세트 나눔', '건전지 넣으면 바로 작동합니다. 성수동 직거래 원해요.', 0, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m1' AND r.code = '1120011400'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '타이니러브 모빌 흑백·컬러 인형 풀세트 나눔');

INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status)
SELECT m.id, 301, r.id, 'USED', '스토케 트립트랩 하이체어 + 베이비세트', '내추럴 컬러이고 찍힘 거의 없습니다. 트레이까지 일괄 판매합니다.', 290000, 'AVAILABLE'
FROM members m, regions r WHERE m.naver_subject = 'dummy_naver_m2' AND r.code = '1156011000'
  AND NOT EXISTS (SELECT 1 FROM trade_posts WHERE title = '스토케 트립트랩 하이체어 + 베이비세트');

COMMIT;
