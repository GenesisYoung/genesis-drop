-- Baseline: the schema exactly as Hibernate (ddl-auto: update) created it on
-- MySQL 8.4 before Flyway was introduced. Existing databases are baselined at
-- version 1 (spring.flyway.baseline-on-migrate) and skip this script; empty
-- databases run it. Do not edit: later changes go into V2+.

CREATE TABLE IF NOT EXISTS `user_tb` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `password` varchar(100) NOT NULL,
  `username` varchar(50) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKlvx22t2upvjxxc86vf5daxc71` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `device_tb` (
  `id` varchar(255) NOT NULL,
  `is_active` bit(1) NOT NULL,
  `device_name` varchar(255) NOT NULL,
  `device_type` int NOT NULL,
  `home_path` varchar(255) DEFAULT NULL,
  `last_seen_at` datetime(6) DEFAULT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `passkey_credential_tb` (
  `credential_id` varchar(512) NOT NULL,
  `attested_credential_data` tinyblob NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `device_id` varchar(255) NOT NULL,
  `signature_count` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`credential_id`),
  UNIQUE KEY `UKhxdvbytxty7mgdeu2cy14gpk` (`device_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `file_tb` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `file_name` varchar(255) NOT NULL,
  `file_path` varchar(255) NOT NULL,
  `file_size` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `incomming_transfers` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `content_type` varchar(255) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `delivered` bit(1) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `file_name` varchar(255) NOT NULL,
  `file_path` varchar(255) NOT NULL,
  `file_size` bigint NOT NULL,
  `from_device_id` varchar(255) NOT NULL,
  `to_device_id` varchar(255) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `transfer_record_tb` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `delivery_mode` varchar(255) NOT NULL,
  `end_time` datetime(6) DEFAULT NULL,
  `file_name` varchar(255) NOT NULL,
  `file_size` bigint NOT NULL,
  `incoming_transfer_id` bigint DEFAULT NULL,
  `source_device_id` varchar(255) NOT NULL,
  `start_time` datetime(6) NOT NULL,
  `target_device_id` varchar(255) NOT NULL,
  `transfer_status` enum('CANCELED','COMPLETED','FAILED','IN_PROGRESS','PENDING') NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
