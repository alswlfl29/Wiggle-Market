-- 꼬물장터 schema.sql · DB ver6
-- MySQL 8.4 / InnoDB / utf8mb4 / UTC DATETIME(6)
-- Fresh, empty schema only. No database name, data deletion, seed, or production migration.
-- Source: edited DB ver5 column tables + 2026-12-19 user decision; 26 tables / 269 columns.
-- Retain order_reservations with 11 columns and one-time conversion to orders.
-- Removed structures are not supplemented from the old ERD or server requirements.
-- members.region is a string; trade_posts keeps region_id.
-- New reports require trade_post_id in the server; nullable storage follows the edited column table.
-- Role, ownership, encrypted plaintext, category policy and state transitions are server checks.
-- This DDL does not implement API permissions, inventory transactions or recovery workers.
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+00:00';
SET SESSION sql_mode = 'STRICT_TRANS_TABLES,NO_ZERO_DATE,NO_ZERO_IN_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
-- Count HELD order_reservations plus HELD/SOLD orders; never count CONSUMED holds again.
-- Convert hold to order atomically without extending the original 30-minute expiration.
-- orders.expires_at equals its reservation.expires_at (server cross-row check).
-- CONSUMED is historical; subsequent allocation belongs to the order.

CREATE TABLE `regions` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `parent_id` BIGINT UNSIGNED NULL,
  `code` VARCHAR(32) NOT NULL,
  `name` VARCHAR(100) NOT NULL,
  `level` VARCHAR(16) NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_regions_1` (`code`),
  KEY `ix_regions_1` (`parent_id`, `id`),
  CONSTRAINT `fk_regions_1` FOREIGN KEY (`parent_id`) REFERENCES `regions` (`id`),
  CONSTRAINT `ck_regions_1` CHECK (`level` IN ('SIDO', 'SIGUNGU', 'DONG')),
  CONSTRAINT `ck_regions_2` CHECK ((`level`='SIDO' AND `parent_id` IS NULL) OR (`level` IN ('SIGUNGU','DONG') AND `parent_id` IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `categories` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `parent_id` BIGINT UNSIGNED NULL,
  `code` VARCHAR(50) NOT NULL,
  `name` VARCHAR(100) NOT NULL,
  `display_order` SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_categories_1` (`code`),
  KEY `ix_categories_1` (`parent_id`, `display_order`, `id`),
  CONSTRAINT `fk_categories_1` FOREIGN KEY (`parent_id`) REFERENCES `categories` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `members` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `naver_subject` VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
  `name` VARCHAR(100) NOT NULL,
  `email` VARCHAR(320) NOT NULL,
  `phone` VARCHAR(11) NOT NULL,
  `nickname` VARCHAR(20) NOT NULL,
  `profile_image_url` TEXT NULL,
  `region` VARCHAR(100) NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_members_1` (`naver_subject`),
  UNIQUE KEY `uq_members_2` (`email`),
  UNIQUE KEY `uq_members_3` (`phone`),
  UNIQUE KEY `uq_members_4` (`nickname`),
  CONSTRAINT `ck_members_1` CHECK (CHAR_LENGTH(TRIM(`name`)) BETWEEN 1 AND 100),
  CONSTRAINT `ck_members_2` CHECK (CHAR_LENGTH(TRIM(`nickname`)) BETWEEN 2 AND 20),
  CONSTRAINT `ck_members_3` CHECK (CHAR_LENGTH(TRIM(`region`)) BETWEEN 1 AND 100),
  CONSTRAINT `ck_members_4` CHECK (`phone` REGEXP '^[0-9]{9,11}$'),
  CONSTRAINT `ck_members_5` CHECK (`profile_image_url` IS NULL OR `profile_image_url` LIKE 'https://%')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `member_roles` (
  `member_id` BIGINT UNSIGNED NOT NULL,
  `role_code` VARCHAR(16) NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`member_id`),
  CONSTRAINT `fk_member_roles_1` FOREIGN KEY (`member_id`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_member_roles_1` CHECK (`role_code` IN ('MEMBER', 'SELLER', 'ADMIN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `seller_profiles` (
  `member_id` BIGINT UNSIGNED NOT NULL,
  `legal_name` VARCHAR(100) NOT NULL,
  `birth_date_enc` TEXT NULL,
  `postal_code` CHAR(5) NOT NULL,
  `road_address_enc` TEXT NOT NULL,
  `detail_address_enc` TEXT NULL,
  `display_name` VARCHAR(100) NOT NULL,
  `store_url` VARCHAR(2048) NULL,
  `introduction` VARCHAR(50) NOT NULL,
  `customer_phone` VARCHAR(11) NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`member_id`),
  KEY `ix_seller_profiles_2` (`display_name`, `member_id`),
  CONSTRAINT `fk_seller_profiles_1` FOREIGN KEY (`member_id`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_seller_profiles_2` CHECK (CHAR_LENGTH(TRIM(`legal_name`)) BETWEEN 1 AND 100),
  CONSTRAINT `ck_seller_profiles_3` CHECK (CHAR_LENGTH(TRIM(`display_name`)) BETWEEN 2 AND 100),
  CONSTRAINT `ck_seller_profiles_4` CHECK (CHAR_LENGTH(TRIM(`introduction`)) BETWEEN 1 AND 50),
  CONSTRAINT `ck_seller_profiles_9` CHECK (`postal_code` REGEXP '^[0-9]{5}$'),
  CONSTRAINT `ck_seller_profiles_10` CHECK (`customer_phone` REGEXP '^[0-9]{9,11}$'),
  CONSTRAINT `ck_seller_profiles_12` CHECK (`store_url` IS NULL OR `store_url` LIKE 'https://%')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `category_product_fields` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `category_id` BIGINT UNSIGNED NOT NULL,
  `field_key` VARCHAR(64) NOT NULL,
  `label` VARCHAR(100) NOT NULL,
  `value_type` VARCHAR(16) NOT NULL,
  `required` BOOLEAN NOT NULL DEFAULT FALSE,
  `source_field` VARCHAR(64) NULL,
  `validation_json` JSON NOT NULL,
  `display_order` SMALLINT UNSIGNED NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_category_product_fields_1` (`category_id`, `field_key`),
  UNIQUE KEY `uq_category_product_fields_2` (`category_id`, `source_field`),
  KEY `ix_category_product_fields_1` (`category_id`, `display_order`, `id`),
  CONSTRAINT `fk_category_product_fields_1` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`),
  CONSTRAINT `ck_category_product_fields_1` CHECK (`value_type` IN ('TEXT', 'NUMBER', 'DATE', 'MONTH', 'SELECT')),
  CONSTRAINT `ck_category_product_fields_2` CHECK (`required` IN (0,1)),
  CONSTRAINT `ck_category_product_fields_3` CHECK (JSON_TYPE(`validation_json`) = 'OBJECT'),
  CONSTRAINT `ck_category_product_fields_4` CHECK (CHAR_LENGTH(TRIM(`field_key`)) BETWEEN 1 AND 64),
  CONSTRAINT `ck_category_product_fields_5` CHECK (CHAR_LENGTH(TRIM(`label`)) BETWEEN 1 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `category_notice_fields` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `category_id` BIGINT UNSIGNED NOT NULL,
  `notice_group_code` VARCHAR(64) NOT NULL,
  `field_key` VARCHAR(64) NOT NULL,
  `label` VARCHAR(100) NOT NULL,
  `value_type` VARCHAR(16) NOT NULL,
  `required` BOOLEAN NOT NULL DEFAULT TRUE,
  `source_field` VARCHAR(64) NULL,
  `validation_json` JSON NOT NULL,
  `display_order` SMALLINT UNSIGNED NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_category_notice_fields_1` (`category_id`, `field_key`),
  KEY `ix_category_notice_fields_1` (`category_id`, `display_order`, `id`),
  CONSTRAINT `fk_category_notice_fields_1` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`),
  CONSTRAINT `ck_category_notice_fields_1` CHECK (`value_type` IN ('TEXT', 'NUMBER', 'DATE', 'MONTH', 'SELECT')),
  CONSTRAINT `ck_category_notice_fields_2` CHECK (`required` IN (0,1)),
  CONSTRAINT `ck_category_notice_fields_3` CHECK (JSON_TYPE(`validation_json`) = 'OBJECT'),
  CONSTRAINT `ck_category_notice_fields_4` CHECK (CHAR_LENGTH(TRIM(`field_key`)) BETWEEN 1 AND 64),
  CONSTRAINT `ck_category_notice_fields_5` CHECK (CHAR_LENGTH(TRIM(`label`)) BETWEEN 1 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `category_certification_types` (
  `category_id` BIGINT UNSIGNED NOT NULL,
  `certification_type` VARCHAR(80) NOT NULL,
  `number_required` BOOLEAN NOT NULL,
  `lookup_supported` BOOLEAN NOT NULL,
  `allow_cert_empty` BOOLEAN NOT NULL DEFAULT FALSE,
  `allow_unsupported` BOOLEAN NOT NULL DEFAULT FALSE,
  `match_required` BOOLEAN NOT NULL DEFAULT TRUE,
  `guidance` VARCHAR(1000) NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`category_id`, `certification_type`),
  CONSTRAINT `fk_category_certification_types_1` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`),
  CONSTRAINT `ck_category_certification_types_1` CHECK (`number_required` IN (0,1)),
  CONSTRAINT `ck_category_certification_types_2` CHECK (`lookup_supported` IN (0,1)),
  CONSTRAINT `ck_category_certification_types_3` CHECK (`allow_cert_empty` IN (0,1)),
  CONSTRAINT `ck_category_certification_types_4` CHECK (`allow_unsupported` IN (0,1)),
  CONSTRAINT `ck_category_certification_types_5` CHECK (`match_required` IN (0,1)),
  CONSTRAINT `ck_category_certification_types_6` CHECK (`certification_type` IN ('SAFETY_CERTIFICATION', 'SAFETY_CONFIRMATION', 'SUPPLIER_CONFORMITY', 'NOT_APPLICABLE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `files` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `owner_id` BIGINT UNSIGNED NOT NULL,
  `purpose` VARCHAR(24) NOT NULL,
  `storage_key` VARCHAR(512) COLLATE utf8mb4_bin NOT NULL,
  `mime_type` VARCHAR(100) NOT NULL,
  `byte_size` BIGINT UNSIGNED NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_files_1` (`storage_key`),
  KEY `ix_files_1` (`owner_id`, `purpose`, `id`),
  CONSTRAINT `fk_files_1` FOREIGN KEY (`owner_id`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_files_1` CHECK (`purpose` IN ('TRADE_IMAGE', 'PRODUCT_GALLERY', 'PRODUCT_BODY')),
  CONSTRAINT `ck_files_2` CHECK (`mime_type` IN ('image/jpeg','image/png')),
  CONSTRAINT `ck_files_3` CHECK (`byte_size` BETWEEN 1 AND 5242880)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `trade_posts` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `author_id` BIGINT UNSIGNED NOT NULL,
  `category_id` BIGINT UNSIGNED NOT NULL,
  `region_id` BIGINT UNSIGNED NOT NULL,
  `trade_type` VARCHAR(12) NOT NULL,
  `title` VARCHAR(100) NOT NULL,
  `body` VARCHAR(750) NOT NULL,
  `price` DECIMAL(19,0) NOT NULL,
  `meeting_place` TEXT NULL,
  `status` VARCHAR(16) NOT NULL,
  `deleted_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  KEY `ix_trade_posts_1` (`deleted_at`, `created_at`, `id`),
  KEY `ix_trade_posts_2` (`author_id`, `deleted_at`, `id`),
  KEY `ix_trade_posts_3` (`region_id`, `deleted_at`, `id`),
  KEY `ix_trade_posts_4` (`category_id`, `deleted_at`, `id`),
  CONSTRAINT `fk_trade_posts_1` FOREIGN KEY (`author_id`) REFERENCES `members` (`id`),
  CONSTRAINT `fk_trade_posts_2` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`),
  CONSTRAINT `fk_trade_posts_3` FOREIGN KEY (`region_id`) REFERENCES `regions` (`id`),
  CONSTRAINT `ck_trade_posts_1` CHECK (`trade_type` IN ('GIVEAWAY', 'USED')),
  CONSTRAINT `ck_trade_posts_2` CHECK (`status` IN ('AVAILABLE', 'RESERVED', 'COMPLETED')),
  CONSTRAINT `ck_trade_posts_3` CHECK (CHAR_LENGTH(TRIM(`title`)) BETWEEN 1 AND 100),
  CONSTRAINT `ck_trade_posts_4` CHECK (CHAR_LENGTH(TRIM(`body`)) BETWEEN 1 AND 750),
  CONSTRAINT `ck_trade_posts_5` CHECK (`price` >= 0 AND (`trade_type` <> 'GIVEAWAY' OR `price`=0)),
  CONSTRAINT `ck_trade_posts_6` CHECK (`deleted_at` IS NULL OR `status`='AVAILABLE')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `trade_post_images` (
  `post_id` BIGINT UNSIGNED NOT NULL,
  `file_id` BIGINT UNSIGNED NOT NULL,
  `display_order` SMALLINT UNSIGNED NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`post_id`, `file_id`),
  UNIQUE KEY `uq_trade_post_images_1` (`post_id`, `display_order`),
  CONSTRAINT `fk_trade_post_images_1` FOREIGN KEY (`post_id`) REFERENCES `trade_posts` (`id`),
  CONSTRAINT `fk_trade_post_images_2` FOREIGN KEY (`file_id`) REFERENCES `files` (`id`),
  CONSTRAINT `ck_trade_post_images_1` CHECK (`display_order` BETWEEN 0 AND 9)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `trade_reservations` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `post_id` BIGINT UNSIGNED NOT NULL,
  `reserved_member_id` BIGINT UNSIGNED NOT NULL,
  `status` VARCHAR(16) NOT NULL,
  `ended_at` DATETIME(6) NULL,
  `cancelled_by` BIGINT UNSIGNED NULL,
  `active_guard` TINYINT GENERATED ALWAYS AS (CASE WHEN `status`='RESERVED' THEN 1 ELSE NULL END) STORED,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_trade_reservations_1` (`post_id`, `active_guard`),
  KEY `ix_trade_reservations_1` (`reserved_member_id`, `created_at`, `id`),
  CONSTRAINT `fk_trade_reservations_1` FOREIGN KEY (`post_id`) REFERENCES `trade_posts` (`id`),
  CONSTRAINT `fk_trade_reservations_2` FOREIGN KEY (`reserved_member_id`) REFERENCES `members` (`id`),
  CONSTRAINT `fk_trade_reservations_3` FOREIGN KEY (`cancelled_by`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_trade_reservations_1` CHECK (`status` IN ('RESERVED', 'CANCELLED', 'COMPLETED')),
  CONSTRAINT `ck_trade_reservations_2` CHECK ((`status`='RESERVED' AND `ended_at` IS NULL AND `cancelled_by` IS NULL) OR (`status`='CANCELLED' AND `ended_at` IS NOT NULL AND `cancelled_by` IS NOT NULL) OR (`status`='COMPLETED' AND `ended_at` IS NOT NULL AND `cancelled_by` IS NULL)),
  CONSTRAINT `ck_trade_reservations_3` CHECK (`ended_at` IS NULL OR `ended_at` >= `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `conversations` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `post_id` BIGINT UNSIGNED NOT NULL,
  `requester_id` BIGINT UNSIGNED NOT NULL,
  `last_sequence` BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `last_message_at` DATETIME(6) NULL,
  `author_seen_sequence` BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `requester_seen_sequence` BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_conversations_1` (`post_id`, `requester_id`),
  KEY `ix_conversations_1` (`requester_id`, `last_message_at`, `id`),
  CONSTRAINT `fk_conversations_1` FOREIGN KEY (`post_id`) REFERENCES `trade_posts` (`id`),
  CONSTRAINT `fk_conversations_2` FOREIGN KEY (`requester_id`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_conversations_1` CHECK (`author_seen_sequence` <= `last_sequence` AND `requester_seen_sequence` <= `last_sequence`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `messages` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `conversation_id` BIGINT UNSIGNED NOT NULL,
  `kind` VARCHAR(16) NOT NULL,
  `sender_id` BIGINT UNSIGNED NULL,
  `client_request_id` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  `reservation_id` BIGINT UNSIGNED NULL,
  `system_event` VARCHAR(24) NULL,
  `sequence_no` BIGINT UNSIGNED NOT NULL,
  `body` MEDIUMTEXT NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_messages_1` (`conversation_id`, `sequence_no`),
  UNIQUE KEY `uq_messages_2` (`sender_id`, `client_request_id`),
  UNIQUE KEY `uq_messages_3` (`conversation_id`, `reservation_id`, `system_event`),
  KEY `ix_messages_1` (`conversation_id`, `kind`, `sequence_no`),
  CONSTRAINT `fk_messages_1` FOREIGN KEY (`conversation_id`) REFERENCES `conversations` (`id`),
  CONSTRAINT `fk_messages_2` FOREIGN KEY (`sender_id`) REFERENCES `members` (`id`),
  CONSTRAINT `fk_messages_3` FOREIGN KEY (`reservation_id`) REFERENCES `trade_reservations` (`id`),
  CONSTRAINT `ck_messages_1` CHECK (`kind` IN ('USER', 'SYSTEM')),
  CONSTRAINT `ck_messages_2` CHECK (`system_event` IS NULL OR `system_event` IN ('RESERVED', 'CANCELLED', 'COMPLETED')),
  CONSTRAINT `ck_messages_3` CHECK (`sequence_no` > 0),
  CONSTRAINT `ck_messages_4` CHECK (CHAR_LENGTH(TRIM(`body`)) BETWEEN 1 AND 65536),
  CONSTRAINT `ck_messages_5` CHECK ((`kind`='USER' AND `sender_id` IS NOT NULL AND `client_request_id` IS NOT NULL AND `reservation_id` IS NULL AND `system_event` IS NULL) OR (`kind`='SYSTEM' AND `sender_id` IS NULL AND `client_request_id` IS NULL AND `reservation_id` IS NOT NULL AND `system_event` IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `products` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `seller_id` BIGINT UNSIGNED NOT NULL,
  `category_id` BIGINT UNSIGNED NOT NULL,
  `name` VARCHAR(100) NOT NULL,
  `model_name` VARCHAR(200) NULL,
  `derivative_model` VARCHAR(200) NULL,
  `seller_sku` VARCHAR(100) NULL,
  `brand` VARCHAR(100) NULL,
  `manufacturer` VARCHAR(200) NULL,
  `manufactured_on` DATE NULL,
  `manufacture_date_precision` VARCHAR(8) NULL,
  `attribute_values` JSON NOT NULL DEFAULT (JSON_OBJECT()),
  `notice_values` JSON NOT NULL DEFAULT (JSON_OBJECT()),
  `quality_assurance` VARCHAR(2000) NOT NULL,
  `description_doc` JSON NOT NULL,
  `certification_type` VARCHAR(80) NOT NULL,
  `certification_number` VARCHAR(100) NULL,
  `version` INT UNSIGNED NOT NULL DEFAULT 1,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_products_1` (`seller_id`, `id`),
  KEY `ix_products_1` (`seller_id`, `created_at`, `id`),
  CONSTRAINT `fk_products_1` FOREIGN KEY (`seller_id`) REFERENCES `seller_profiles` (`member_id`),
  CONSTRAINT `fk_products_2` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`),
  CONSTRAINT `fk_products_3` FOREIGN KEY (`category_id`, `certification_type`) REFERENCES `category_certification_types` (`category_id`, `certification_type`),
  CONSTRAINT `ck_products_1` CHECK (CHAR_LENGTH(TRIM(`name`)) BETWEEN 1 AND 100),
  CONSTRAINT `ck_products_2` CHECK (CHAR_LENGTH(TRIM(`quality_assurance`)) BETWEEN 1 AND 2000),
  CONSTRAINT `ck_products_3` CHECK (`model_name` IS NULL OR (CHAR_LENGTH(TRIM(`model_name`)) BETWEEN 1 AND 200)),
  CONSTRAINT `ck_products_4` CHECK (`derivative_model` IS NULL OR (CHAR_LENGTH(TRIM(`derivative_model`)) BETWEEN 1 AND 200)),
  CONSTRAINT `ck_products_5` CHECK (`manufacturer` IS NULL OR (CHAR_LENGTH(TRIM(`manufacturer`)) BETWEEN 1 AND 200)),
  CONSTRAINT `ck_products_6` CHECK (JSON_TYPE(`attribute_values`) = 'OBJECT'),
  CONSTRAINT `ck_products_7` CHECK (JSON_TYPE(`notice_values`) = 'OBJECT'),
  CONSTRAINT `ck_products_8` CHECK (JSON_TYPE(`description_doc`) = 'OBJECT'),
  CONSTRAINT `ck_products_9` CHECK (`manufacture_date_precision` IS NULL OR `manufacture_date_precision` IN ('DAY', 'MONTH')),
  CONSTRAINT `ck_products_10` CHECK ((`manufactured_on` IS NULL AND `manufacture_date_precision` IS NULL) OR (`manufactured_on` IS NOT NULL AND `manufacture_date_precision` IS NOT NULL AND (`manufacture_date_precision`='DAY' OR DAYOFMONTH(`manufactured_on`)=1))),
  CONSTRAINT `ck_products_11` CHECK (`version` > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `product_images` (
  `product_id` BIGINT UNSIGNED NOT NULL,
  `file_id` BIGINT UNSIGNED NOT NULL,
  `display_order` SMALLINT UNSIGNED NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`product_id`, `file_id`),
  UNIQUE KEY `uq_product_images_1` (`product_id`, `display_order`),
  CONSTRAINT `fk_product_images_1` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`),
  CONSTRAINT `fk_product_images_2` FOREIGN KEY (`file_id`) REFERENCES `files` (`id`),
  CONSTRAINT `ck_product_images_1` CHECK (`display_order` BETWEEN 0 AND 9)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `product_description_images` (
  `product_id` BIGINT UNSIGNED NOT NULL,
  `file_id` BIGINT UNSIGNED NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`product_id`, `file_id`),
  CONSTRAINT `fk_product_description_images_1` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`),
  CONSTRAINT `fk_product_description_images_2` FOREIGN KEY (`file_id`) REFERENCES `files` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `product_checks` (
  `product_id` BIGINT UNSIGNED NOT NULL,
  `check_kind` VARCHAR(16) NOT NULL,
  `result_status` VARCHAR(20) NOT NULL,
  `match_status` VARCHAR(20) NOT NULL,
  `restriction_found` BOOLEAN NULL,
  `result_data` JSON NULL,
  `checked_at` DATETIME(6) NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`product_id`, `check_kind`),
  CONSTRAINT `fk_product_checks_1` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`),
  CONSTRAINT `ck_product_checks_1` CHECK (`check_kind` IN ('CERTIFICATION', 'RECALL')),
  CONSTRAINT `ck_product_checks_2` CHECK (`result_status` IN ('SUCCESS', 'EMPTY', 'UNSUPPORTED', 'ERROR')),
  CONSTRAINT `ck_product_checks_3` CHECK (`match_status` IN ('MATCH', 'MISMATCH', 'INDETERMINATE', 'NOT_APPLICABLE')),
  CONSTRAINT `ck_product_checks_4` CHECK (`restriction_found` IS NULL OR `restriction_found` IN (0,1)),
  CONSTRAINT `ck_product_checks_5` CHECK (`result_data` IS NULL OR JSON_TYPE(`result_data`) = 'OBJECT'),
  CONSTRAINT `ck_product_checks_6` CHECK (`result_status` NOT IN ('ERROR','UNSUPPORTED') OR `restriction_found` IS NULL),
  CONSTRAINT `ck_product_checks_7` CHECK (`check_kind`<>'RECALL' OR `result_status`<>'EMPTY' OR (`match_status`='NOT_APPLICABLE' AND `restriction_found` IS NOT NULL AND `restriction_found`=0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `sales` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `seller_id` BIGINT UNSIGNED NOT NULL,
  `product_id` BIGINT UNSIGNED NOT NULL,
  `title` VARCHAR(100) NOT NULL,
  `category_id` BIGINT UNSIGNED NOT NULL,
  `unit_price` DECIMAL(19,0) NOT NULL,
  `supply_quantity` INT UNSIGNED NOT NULL,
  `per_member_limit` INT UNSIGNED NOT NULL,
  `held_quantity` INT UNSIGNED NOT NULL DEFAULT 0,
  `sold_quantity` INT UNSIGNED NOT NULL DEFAULT 0,
  `starts_at` DATETIME(6) NOT NULL,
  `ends_at` DATETIME(6) NOT NULL,
  `delivery_fee` DECIMAL(19,0) NOT NULL,
  `dispatch_notice` VARCHAR(1000) NOT NULL,
  `version` INT UNSIGNED NOT NULL DEFAULT 1,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_sales_1` (`product_id`),
  UNIQUE KEY `uq_sales_2` (`seller_id`, `id`),
  KEY `ix_sales_1` (`starts_at`, `id`),
  KEY `ix_sales_2` (`seller_id`, `starts_at`, `id`),
  KEY `ix_sales_3` (`category_id`, `unit_price`, `id`),
  CONSTRAINT `fk_sales_1` FOREIGN KEY (`seller_id`) REFERENCES `seller_profiles` (`member_id`),
  CONSTRAINT `fk_sales_2` FOREIGN KEY (`seller_id`, `product_id`) REFERENCES `products` (`seller_id`, `id`),
  CONSTRAINT `fk_sales_3` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`),
  CONSTRAINT `ck_sales_1` CHECK (`unit_price` BETWEEN 0 AND 10000000),
  CONSTRAINT `ck_sales_2` CHECK (`delivery_fee` BETWEEN 0 AND 10000000),
  CONSTRAINT `ck_sales_3` CHECK (`supply_quantity` BETWEEN 0 AND 10000),
  CONSTRAINT `ck_sales_4` CHECK (`per_member_limit` BETWEEN 0 AND 100 AND `per_member_limit` <= `supply_quantity`),
  CONSTRAINT `ck_sales_5` CHECK (CAST(`held_quantity` AS DECIMAL(20,0))+CAST(`sold_quantity` AS DECIMAL(20,0)) <= `supply_quantity`),
  CONSTRAINT `ck_sales_6` CHECK (`starts_at` < `ends_at`),
  CONSTRAINT `ck_sales_7` CHECK (`version` > 0),
  CONSTRAINT `ck_sales_8` CHECK (CHAR_LENGTH(TRIM(`title`)) BETWEEN 1 AND 100),
  CONSTRAINT `ck_sales_9` CHECK (CHAR_LENGTH(TRIM(`dispatch_notice`)) BETWEEN 1 AND 1000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `sale_member_usage` (
  `sale_id` BIGINT UNSIGNED NOT NULL,
  `member_id` BIGINT UNSIGNED NOT NULL,
  `held_quantity` INT UNSIGNED NOT NULL DEFAULT 0,
  `paid_quantity` INT UNSIGNED NOT NULL DEFAULT 0,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`sale_id`, `member_id`),
  CONSTRAINT `fk_sale_member_usage_1` FOREIGN KEY (`sale_id`) REFERENCES `sales` (`id`),
  CONSTRAINT `fk_sale_member_usage_2` FOREIGN KEY (`member_id`) REFERENCES `members` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `order_reservations` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `buyer_id` BIGINT UNSIGNED NOT NULL,
  `sale_id` BIGINT UNSIGNED NOT NULL,
  `quantity` INT UNSIGNED NOT NULL,
  `client_request_id` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `state` VARCHAR(16) NOT NULL,
  `expires_at` DATETIME(6) NOT NULL,
  `consumed_at` DATETIME(6) NULL,
  `released_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_order_reservations_1` (`buyer_id`, `client_request_id`),
  UNIQUE KEY `uq_order_reservations_2` (`id`, `buyer_id`, `sale_id`, `quantity`),
  KEY `ix_order_reservations_1` (`state`, `expires_at`, `id`),
  KEY `ix_order_reservations_2` (`sale_id`, `state`, `id`),
  KEY `ix_order_reservations_3` (`buyer_id`, `sale_id`, `state`, `id`),
  CONSTRAINT `fk_order_reservations_1` FOREIGN KEY (`sale_id`) REFERENCES `sales` (`id`),
  CONSTRAINT `fk_order_reservations_2` FOREIGN KEY (`buyer_id`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_order_reservations_1` CHECK (`state` IN ('HELD', 'CONSUMED', 'RELEASED')),
  CONSTRAINT `ck_order_reservations_2` CHECK (`quantity` BETWEEN 1 AND 100),
  CONSTRAINT `ck_order_reservations_3` CHECK (`expires_at` = `created_at` + INTERVAL 30 MINUTE),
  CONSTRAINT `ck_order_reservations_4` CHECK ((`state`='HELD' AND `consumed_at` IS NULL AND `released_at` IS NULL) OR (`state`='CONSUMED' AND `consumed_at` IS NOT NULL AND `released_at` IS NULL) OR (`state`='RELEASED' AND `consumed_at` IS NULL AND `released_at` IS NOT NULL)),
  CONSTRAINT `ck_order_reservations_5` CHECK (`consumed_at` IS NULL OR (`consumed_at` >= `created_at` AND `consumed_at` < `expires_at`)),
  CONSTRAINT `ck_order_reservations_6` CHECK (`released_at` IS NULL OR `released_at` >= `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `orders` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `reservation_id` BIGINT UNSIGNED NOT NULL,
  `order_number` VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `sale_id` BIGINT UNSIGNED NOT NULL,
  `buyer_id` BIGINT UNSIGNED NOT NULL,
  `client_request_id` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `unit_price` DECIMAL(19,0) NOT NULL,
  `quantity` INT UNSIGNED NOT NULL,
  `delivery_fee` DECIMAL(19,0) NOT NULL,
  `total_amount` DECIMAL(19,0) NOT NULL,
  `product_snapshot` JSON NOT NULL,
  `dispatch_notice` VARCHAR(1000) NOT NULL,
  `status` VARCHAR(24) NOT NULL,
  `allocation_state` VARCHAR(16) NOT NULL,
  `expires_at` DATETIME(6) NOT NULL,
  `paid_at` DATETIME(6) NULL,
  `cancelled_at` DATETIME(6) NULL,
  `payment_provider` VARCHAR(16) NOT NULL,
  `payment_key` VARCHAR(512) CHARACTER SET ascii COLLATE ascii_bin NULL,
  `payment_status` VARCHAR(24) NOT NULL,
  `cancel_origin` VARCHAR(24) NULL,
  `recipient_name_enc` TEXT NOT NULL,
  `phone_enc` TEXT NOT NULL,
  `postal_code` CHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `road_address_enc` TEXT NOT NULL,
  `detail_address_enc` TEXT NULL,
  `delivery_request_enc` TEXT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_orders_1` (`buyer_id`, `client_request_id`),
  UNIQUE KEY `uq_orders_2` (`order_number`),
  UNIQUE KEY `uq_orders_3` (`payment_key`),
  UNIQUE KEY `uq_orders_4` (`reservation_id`),
  KEY `ix_orders_1` (`sale_id`, `status`, `created_at`, `id`),
  KEY `ix_orders_2` (`buyer_id`, `status`, `created_at`, `id`),
  KEY `ix_orders_3` (`status`, `payment_status`, `expires_at`, `id`),
  CONSTRAINT `fk_orders_1` FOREIGN KEY (`sale_id`) REFERENCES `sales` (`id`),
  CONSTRAINT `fk_orders_2` FOREIGN KEY (`buyer_id`) REFERENCES `members` (`id`),
  CONSTRAINT `fk_orders_3` FOREIGN KEY (`reservation_id`, `buyer_id`, `sale_id`, `quantity`) REFERENCES `order_reservations` (`id`, `buyer_id`, `sale_id`, `quantity`),
  CONSTRAINT `ck_orders_1` CHECK (`unit_price` BETWEEN 0 AND 10000000),
  CONSTRAINT `ck_orders_2` CHECK (`delivery_fee` BETWEEN 0 AND 10000000),
  CONSTRAINT `ck_orders_3` CHECK (`total_amount` BETWEEN 0 AND 10000000),
  CONSTRAINT `ck_orders_4` CHECK (`quantity` BETWEEN 1 AND 100),
  CONSTRAINT `ck_orders_5` CHECK (`total_amount` = `unit_price` * `quantity` + `delivery_fee`),
  CONSTRAINT `ck_orders_6` CHECK (JSON_TYPE(`product_snapshot`) = 'OBJECT'),
  CONSTRAINT `ck_orders_7` CHECK (CHAR_LENGTH(TRIM(`dispatch_notice`)) BETWEEN 1 AND 1000),
  CONSTRAINT `ck_orders_8` CHECK (`expires_at` > `created_at`),
  CONSTRAINT `ck_orders_9` CHECK (`status` IN ('PAYMENT_PENDING', 'PAID', 'FAILED', 'EXPIRED', 'CANCELLED')),
  CONSTRAINT `ck_orders_10` CHECK (`allocation_state` IN ('HELD', 'SOLD', 'RELEASED')),
  CONSTRAINT `ck_orders_11` CHECK (`payment_provider` IN ('TOSS_TEST', 'NO_CHARGE')),
  CONSTRAINT `ck_orders_12` CHECK (`payment_status` IN ('READY', 'APPROVING', 'APPROVAL_UNKNOWN', 'SUCCEEDED', 'CANCELLING', 'CANCEL_UNKNOWN', 'FAILED', 'CANCELLED')),
  CONSTRAINT `ck_orders_13` CHECK (`cancel_origin` IS NULL OR `cancel_origin` IN ('BUYER', 'SYSTEM_LATE_APPROVAL')),
  CONSTRAINT `ck_orders_14` CHECK ((`status`='PAYMENT_PENDING' AND `payment_status` IN ('READY','APPROVING','APPROVAL_UNKNOWN') AND `allocation_state`='HELD') OR (`status`='PAID' AND `payment_status` IN ('SUCCEEDED','CANCELLING','CANCEL_UNKNOWN') AND (`allocation_state`='SOLD' OR (`allocation_state` IN ('HELD','RELEASED') AND `cancel_origin` IS NOT NULL AND `cancel_origin`='SYSTEM_LATE_APPROVAL'))) OR (`status` IN ('FAILED','EXPIRED') AND `payment_status`='FAILED' AND `allocation_state`='RELEASED') OR (`status`='CANCELLED' AND `payment_status`='CANCELLED' AND `allocation_state`='RELEASED')),
  CONSTRAINT `ck_orders_15` CHECK ((`status` IN ('PAID','CANCELLED') AND `paid_at` IS NOT NULL AND `paid_at`>=`created_at`) OR (`status` NOT IN ('PAID','CANCELLED') AND `paid_at` IS NULL)),
  CONSTRAINT `ck_orders_16` CHECK ((`status`='CANCELLED' AND `cancelled_at` IS NOT NULL AND `paid_at` IS NOT NULL AND `cancelled_at`>=`paid_at`) OR (`status`<>'CANCELLED' AND `cancelled_at` IS NULL)),
  CONSTRAINT `ck_orders_17` CHECK (`payment_status` NOT IN ('CANCELLING','CANCEL_UNKNOWN','CANCELLED') OR `cancel_origin` IS NOT NULL),
  CONSTRAINT `ck_orders_18` CHECK ((`payment_provider`='NO_CHARGE' AND `total_amount`=0 AND `payment_key` IS NULL AND ((`status`='PAID' AND `payment_status`='SUCCEEDED' AND `allocation_state`='SOLD') OR (`status`='CANCELLED' AND `payment_status`='CANCELLED' AND `allocation_state`='RELEASED'))) OR (`payment_provider`='TOSS_TEST' AND `total_amount`>0)),
  CONSTRAINT `ck_orders_19` CHECK (`payment_provider`<>'TOSS_TEST' OR (`payment_status`='READY' AND `payment_key` IS NULL) OR (`status`='EXPIRED' AND `payment_key` IS NULL) OR (`payment_status` IN ('APPROVING','APPROVAL_UNKNOWN','SUCCEEDED','CANCELLING','CANCEL_UNKNOWN','CANCELLED') AND `payment_key` IS NOT NULL) OR (`status`='FAILED' AND `payment_status`='FAILED')),
  CONSTRAINT `ck_orders_20` CHECK (`postal_code` REGEXP '^[0-9]{5}$')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `payment_operations` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `order_id` BIGINT UNSIGNED NOT NULL,
  `kind` VARCHAR(16) NOT NULL,
  `origin` VARCHAR(24) NOT NULL,
  `request_id` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `idempotency_key` VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `status` VARCHAR(16) NOT NULL,
  `active_guard` TINYINT GENERATED ALWAYS AS (CASE WHEN `status` IN ('PENDING','IN_FLIGHT','UNKNOWN') THEN 1 ELSE NULL END) STORED,
  `attempt_count` INT UNSIGNED NOT NULL DEFAULT 0,
  `next_check_at` DATETIME(6) NULL,
  `lease_until` DATETIME(6) NULL,
  `provider_error_code` VARCHAR(100) NULL,
  `finished_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_payment_operations_1` (`request_id`),
  UNIQUE KEY `uq_payment_operations_2` (`idempotency_key`),
  UNIQUE KEY `uq_payment_operations_3` (`order_id`, `kind`, `active_guard`),
  KEY `ix_payment_operations_1` (`status`, `next_check_at`, `id`),
  KEY `ix_payment_operations_2` (`order_id`, `created_at`, `id`),
  CONSTRAINT `fk_payment_operations_1` FOREIGN KEY (`order_id`) REFERENCES `orders` (`id`),
  CONSTRAINT `ck_payment_operations_1` CHECK (`kind` IN ('APPROVE', 'CANCEL')),
  CONSTRAINT `ck_payment_operations_2` CHECK (`origin` IN ('BUYER', 'SYSTEM_LATE_APPROVAL')),
  CONSTRAINT `ck_payment_operations_3` CHECK (`status` IN ('PENDING', 'IN_FLIGHT', 'UNKNOWN', 'SUCCEEDED', 'FAILED')),
  CONSTRAINT `ck_payment_operations_4` CHECK (`kind`<>'APPROVE' OR `origin`='BUYER'),
  CONSTRAINT `ck_payment_operations_5` CHECK ((`status` IN ('SUCCEEDED','FAILED') AND `finished_at` IS NOT NULL) OR (`status` IN ('PENDING','IN_FLIGHT','UNKNOWN') AND `finished_at` IS NULL)),
  CONSTRAINT `ck_payment_operations_6` CHECK (`finished_at` IS NULL OR `finished_at` >= `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `product_questions` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `sale_id` BIGINT UNSIGNED NOT NULL,
  `author_id` BIGINT UNSIGNED NOT NULL,
  `title` VARCHAR(100) NULL,
  `body` TEXT NULL,
  `answer_id` BIGINT UNSIGNED NULL,
  `deleted_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_product_questions_1` (`answer_id`),
  KEY `ix_product_questions_1` (`sale_id`, `deleted_at`, `created_at`, `id`),
  KEY `ix_product_questions_2` (`author_id`, `sale_id`, `deleted_at`, `id`),
  CONSTRAINT `fk_product_questions_1` FOREIGN KEY (`sale_id`) REFERENCES `sales` (`id`),
  CONSTRAINT `fk_product_questions_2` FOREIGN KEY (`author_id`) REFERENCES `members` (`id`),
  CONSTRAINT `ck_product_questions_1` CHECK ((`deleted_at` IS NULL AND `title` IS NOT NULL AND `body` IS NOT NULL AND CHAR_LENGTH(TRIM(`title`)) BETWEEN 1 AND 100 AND CHAR_LENGTH(TRIM(`body`)) BETWEEN 1 AND 1000) OR (`deleted_at` IS NOT NULL AND `title` IS NULL AND `body` IS NULL AND `answer_id` IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `question_answers` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `question_id` BIGINT UNSIGNED NOT NULL,
  `author_id` BIGINT UNSIGNED NOT NULL,
  `body` TEXT NULL,
  `deleted_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  KEY `ix_question_answers_1` (`question_id`, `deleted_at`, `created_at`, `id`),
  CONSTRAINT `fk_question_answers_1` FOREIGN KEY (`question_id`) REFERENCES `product_questions` (`id`),
  CONSTRAINT `fk_question_answers_2` FOREIGN KEY (`author_id`) REFERENCES `seller_profiles` (`member_id`),
  CONSTRAINT `ck_question_answers_1` CHECK ((`deleted_at` IS NULL AND `body` IS NOT NULL AND CHAR_LENGTH(TRIM(`body`)) BETWEEN 1 AND 2000) OR (`deleted_at` IS NOT NULL AND `body` IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `reports` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `reporter_id` BIGINT UNSIGNED NOT NULL,
  `trade_post_id` BIGINT UNSIGNED NULL,
  `conversation_id` BIGINT UNSIGNED NULL,
  `reported_member_id` BIGINT UNSIGNED NOT NULL,
  `reason_code` VARCHAR(32) NOT NULL,
  `body` TEXT NOT NULL,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_reports_1` (`reporter_id`, `trade_post_id`, `reported_member_id`),
  KEY `ix_reports_1` (`created_at`, `id`),
  KEY `ix_reports_2` (`reporter_id`, `created_at`, `id`),
  CONSTRAINT `fk_reports_1` FOREIGN KEY (`reporter_id`) REFERENCES `members` (`id`),
  CONSTRAINT `fk_reports_2` FOREIGN KEY (`reported_member_id`) REFERENCES `members` (`id`),
  CONSTRAINT `fk_reports_3` FOREIGN KEY (`trade_post_id`) REFERENCES `trade_posts` (`id`),
  CONSTRAINT `fk_reports_5` FOREIGN KEY (`conversation_id`) REFERENCES `conversations` (`id`),
  CONSTRAINT `ck_reports_1` CHECK (`reason_code` IN ('NO_SHOW', 'CONDITION_MISMATCH', 'ADVANCE_PAYMENT', 'PERSONAL_DATA', 'OTHER')),
  CONSTRAINT `ck_reports_3` CHECK (CHAR_LENGTH(TRIM(`body`)) BETWEEN 1 AND 2000),
  CONSTRAINT `ck_reports_5` CHECK (`reporter_id` <> `reported_member_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE `product_questions` ADD CONSTRAINT `fk_product_questions_current_answer` FOREIGN KEY (`answer_id`) REFERENCES `question_answers` (`id`);
