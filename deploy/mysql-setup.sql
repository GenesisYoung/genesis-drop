-- One-time setup of the Genesis Drop database on the shared MySQL 8.4 container
-- (genesis-mysql). Touches only the genesis_drop database and user.
--
-- 1. Replace CHANGE_ME (both the placeholder below and DB_PASSWORD in .env) with
--    the same strong password, e.g. from: openssl rand -base64 33
-- 2. Run as root:
--      docker exec -i genesis-mysql mysql -uroot -p < deploy/mysql-setup.sql
-- Re-running is safe: nothing is dropped, an existing user keeps its password.

CREATE DATABASE IF NOT EXISTS genesis_drop
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

-- '%' because containers on the shared network get changing addresses; MySQL's
-- port is not published outside Docker.
CREATE USER IF NOT EXISTS 'genesis_drop'@'%' IDENTIFIED BY 'CHANGE_ME';

-- What the app and its Flyway migrations need, on this database only. DROP is
-- deliberately not granted.
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES
  ON genesis_drop.* TO 'genesis_drop'@'%';
