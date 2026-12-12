-- =====================================================
-- Expense Tracker API
-- Phase 2: MySQL Database Verification
-- Compatible with MySQL Workbench and MySQL CLI
-- Verified environment: MySQL 8.0.46
-- =====================================================

-- Select the database used by the application.
-- Change this name if DB_URL points to another schema.

USE expense_tracker_phase2;

-- 1. Verify database and MySQL version

SELECT
    DATABASE() AS current_database,
    VERSION() AS mysql_version;


-- 2. Verify tables
-- Expected: categories, transactions, users

SHOW TABLES;


-- 3. Verify table columns

DESCRIBE users;
DESCRIBE categories;
DESCRIBE transactions;


-- 4. Verify column counts
-- Expected:
-- categories   : 7
-- transactions : 9
-- users        : 7
-- Total        : 23

SELECT
    TABLE_NAME,
    COUNT(*) AS column_count
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
GROUP BY TABLE_NAME
ORDER BY TABLE_NAME;


-- 5. Verify complete table definitions

SHOW CREATE TABLE users;
SHOW CREATE TABLE categories;
SHOW CREATE TABLE transactions;


-- 6. Verify database indexes

SHOW INDEX FROM users;
SHOW INDEX FROM categories;
SHOW INDEX FROM transactions;


-- 7. Consolidated index verification
-- Expected: 12 distinct indexes,
-- including 3 primary keys

SELECT
    TABLE_NAME,
    INDEX_NAME,
    NON_UNIQUE,
    GROUP_CONCAT(
        COLUMN_NAME ORDER BY SEQ_IN_INDEX
        SEPARATOR ', '
    ) AS indexed_columns
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
GROUP BY TABLE_NAME, INDEX_NAME, NON_UNIQUE
ORDER BY TABLE_NAME, INDEX_NAME;


-- 8. Verify primary keys
-- Expected: 3 primary keys

SELECT
    TABLE_NAME,
    COLUMN_NAME,
    CONSTRAINT_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE()
  AND CONSTRAINT_NAME = 'PRIMARY'
ORDER BY TABLE_NAME, ORDINAL_POSITION;


-- 9. Verify foreign keys
-- Expected: 3 foreign keys
--
-- categories.user_id -> users.id
-- transactions.user_id -> users.id
-- transactions.category_id -> categories.id

SELECT
    TABLE_NAME,
    COLUMN_NAME,
    CONSTRAINT_NAME,
    REFERENCED_TABLE_NAME,
    REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE()
  AND REFERENCED_TABLE_NAME IS NOT NULL
ORDER BY TABLE_NAME, COLUMN_NAME;


-- 10. Verify unique constraints
-- Expected:
-- users.email
-- categories(user_id, name, type)

SELECT
    TABLE_NAME,
    INDEX_NAME,
    GROUP_CONCAT(
        COLUMN_NAME ORDER BY SEQ_IN_INDEX
        SEPARATOR ', '
    ) AS indexed_columns
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND NON_UNIQUE = 0
  AND INDEX_NAME != 'PRIMARY'
GROUP BY TABLE_NAME, INDEX_NAME
ORDER BY TABLE_NAME, INDEX_NAME;


-- 11. Verify transaction amount precision
-- Expected: DECIMAL(15,2), NOT NULL

SELECT
    TABLE_NAME,
    COLUMN_NAME,
    DATA_TYPE,
    NUMERIC_PRECISION,
    NUMERIC_SCALE,
    IS_NULLABLE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'transactions'
  AND COLUMN_NAME = 'amount';


-- 12. Verify record counts
-- A fresh database should contain zero records.
-- Existing valid records are also acceptable.

SELECT
    'users' AS table_name,
    COUNT(*) AS total_records
FROM users

UNION ALL

SELECT
    'categories',
    COUNT(*)
FROM categories

UNION ALL

SELECT
    'transactions',
    COUNT(*)
FROM transactions;


-- =====================================================
-- Expected Phase 2 verification summary:
--
-- Tables             : 3
-- Columns            : 23
-- Primary keys       : 3
-- Foreign keys       : 3
-- Unique constraints : 2 (excluding primary keys)
-- Distinct indexes   : 12
-- Amount precision   : DECIMAL(15,2)
--
-- End of Phase 2 verification
-- =====================================================
