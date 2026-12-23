-- 0005_trade_demo_data.sql로 추가한 더미 회원·거래글 정리

START TRANSACTION;

DELETE tp FROM trade_posts tp
JOIN members m ON tp.author_id = m.id
WHERE m.naver_subject IN ('dummy_naver_m1', 'dummy_naver_m2', 'dummy_naver_m3');

DELETE mr FROM member_roles mr
JOIN members m ON mr.member_id = m.id
WHERE m.naver_subject IN ('dummy_naver_m1', 'dummy_naver_m2', 'dummy_naver_m3');

DELETE FROM members
WHERE naver_subject IN ('dummy_naver_m1', 'dummy_naver_m2', 'dummy_naver_m3');

COMMIT;
