-- 0003_ticketing_demo_data.sql로 넣은 더미 데이터 정리.
-- 더미 판매자(naver_subject 'demo-seller-0001')의 상품·판매와, 그 판매에 테스트로 생긴 문의·답변·확보·주문·결제 작업을 모두 삭제한다.
-- 다른 판매자·구매자의 데이터는 건드리지 않는다. 구매자 계정(members)은 삭제하지 않는다.
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+00:00';

START TRANSACTION;

SET @seller_id = (SELECT id FROM `members` WHERE `naver_subject` = 'demo-seller-0001');

UPDATE `product_questions` SET `answer_id` = NULL
WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id);
DELETE FROM `question_answers`
WHERE `question_id` IN (SELECT id FROM `product_questions` WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id));
DELETE FROM `product_questions` WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id);
DELETE FROM `payment_operations`
WHERE `order_id` IN (SELECT id FROM `orders` WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id));
DELETE FROM `orders` WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id);
DELETE FROM `order_reservations` WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id);
DELETE FROM `sale_member_usage` WHERE `sale_id` IN (SELECT id FROM `sales` WHERE `seller_id` = @seller_id);
DELETE FROM `sales` WHERE `seller_id` = @seller_id;
DELETE FROM `product_checks` WHERE `product_id` IN (SELECT id FROM `products` WHERE `seller_id` = @seller_id);
DELETE FROM `products` WHERE `seller_id` = @seller_id;
DELETE FROM `seller_profiles` WHERE `member_id` = @seller_id;
DELETE FROM `member_roles` WHERE `member_id` = @seller_id;
DELETE FROM `members` WHERE `id` = @seller_id;

COMMIT;
