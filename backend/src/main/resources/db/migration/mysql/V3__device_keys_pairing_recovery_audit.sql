-- Device keys, passkey metadata, pairing (approve from another device),
-- recovery codes and the security audit log. Additive only: no data is removed.

ALTER TABLE `passkey_credential_tb`
  ADD COLUMN `label` varchar(100) NULL,
  ADD COLUMN `last_used_at` datetime(6) NULL,
  ADD COLUMN `backup_eligible` bit(1) NULL,
  ADD COLUMN `backup_state` bit(1) NULL,
  ADD COLUMN `uv_initialized` bit(1) NULL,
  ADD COLUMN `aaguid` varchar(36) NULL,
  ADD COLUMN `transports` varchar(255) NULL;

CREATE INDEX `idx_passkey_credential_user` ON `passkey_credential_tb` (`user_id`);
CREATE INDEX `idx_passkey_credential_device` ON `passkey_credential_tb` (`device_id`);

-- Existing devices were bound by the passkey-only flow and have no key yet:
-- they are 'legacy' and get a key on their next passkey sign-in.
ALTER TABLE `device_tb`
  ADD COLUMN `public_key` varchar(512) NULL,
  ADD COLUMN `key_alg` varchar(16) NULL,
  ADD COLUMN `bound_via` varchar(16) NOT NULL DEFAULT 'legacy',
  ADD COLUMN `created_at` datetime(6) NULL,
  ADD COLUMN `revoked_at` datetime(6) NULL;

UPDATE `device_tb` SET `created_at` = COALESCE(`last_seen_at`, UTC_TIMESTAMP(6)) WHERE `created_at` IS NULL;

CREATE INDEX `idx_device_user` ON `device_tb` (`user_id`);

CREATE TABLE `pairing_request_tb` (
  `id` varchar(36) NOT NULL,
  `code_hash` varchar(64) NOT NULL,
  `poll_secret_hash` varchar(64) NOT NULL,
  `user_id` bigint NULL,
  `public_key` varchar(512) NOT NULL,
  `key_alg` varchar(16) NOT NULL,
  `device_name` varchar(100) NOT NULL,
  `device_type` int NOT NULL,
  `user_agent` varchar(255) NULL,
  `ip_address` varchar(64) NULL,
  `status` varchar(16) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `approved_at` datetime(6) NULL,
  `approved_by_device_id` varchar(255) NULL,
  `device_id` varchar(255) NULL,
  `claimed_at` datetime(6) NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pairing_code_hash` (`code_hash`),
  KEY `idx_pairing_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `recovery_code_tb` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `code_hash` varchar(100) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `used_at` datetime(6) NULL,
  PRIMARY KEY (`id`),
  KEY `idx_recovery_code_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `audit_event_tb` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NULL,
  `event_type` varchar(40) NOT NULL,
  `detail` varchar(500) NULL,
  `device_id` varchar(255) NULL,
  `ip_address` varchar(64) NULL,
  `user_agent` varchar(255) NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_audit_user_created` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
