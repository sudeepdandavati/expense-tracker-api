-- Phase 2 MySQL verification (run in MySQL Workbench against expense_tracker)
USE expense_tracker;

SHOW TABLES;

DESCRIBE users;
DESCRIBE categories;
DESCRIBE transactions;

SHOW CREATE TABLE users\G
SHOW CREATE TABLE categories\G
SHOW CREATE TABLE transactions\G

SHOW INDEX FROM users;
SHOW INDEX FROM categories;
SHOW INDEX FROM transactions;

SELECT
    TABLE_NAME,
    COLUMN_NAME,
    CONSTRAINT_NAME,
    REFERENCED_TABLE_NAME,
    REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = 'expense_tracker'
  AND REFERENCED_TABLE_NAME IS NOT NULL
ORDER BY TABLE_NAME, COLUMN_NAME;

SELECT 'users' AS tbl, COUNT(*) AS row_count FROM users
UNION ALL
SELECT 'categories', COUNT(*) FROM categories
UNION ALL
SELECT 'transactions', COUNT(*) FROM transactions;