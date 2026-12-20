-- Read-only checks for a completed Phase 4 manual category run.
-- This script selects expense_tracker_category_manual and does not modify data.
-- Do not run INSERT, UPDATE, DELETE, DROP, TRUNCATE, or ALTER from this file.
--
-- Category IDs 3 and 4 are specific to the completed manual run that used
-- phase4-user-a@example.com and phase4-user-b@example.com. Future runs can
-- assign different identity values. Adjust those ID literals before reusing
-- the ID-specific queries.
--
-- The password and password-hash columns are intentionally omitted.

USE expense_tracker_category_manual;

-- 1. Active database
SELECT DATABASE() AS active_database;

-- 2. Test User A and User B, excluding passwords and password hashes
SELECT id, name, email, role, created_at, updated_at
FROM users
WHERE email IN (
    'phase4-user-a@example.com',
    'phase4-user-b@example.com'
)
ORDER BY email;

-- 3. Categories belonging to the two test users, including owner email and timestamps
SELECT
    c.id,
    c.name,
    c.type,
    c.description,
    u.email AS owner_email,
    c.created_at,
    c.updated_at
FROM categories c
INNER JOIN users u ON u.id = c.user_id
WHERE u.email IN (
    'phase4-user-a@example.com',
    'phase4-user-b@example.com'
)
ORDER BY u.email, c.name, c.id;

-- 4. Deleted category ID 3 from the completed manual run.
-- Expected after PM22: 0 rows. Adjust the ID for a later run.
SELECT
    c.id,
    c.name,
    c.type,
    c.description,
    u.email AS owner_email,
    c.created_at,
    c.updated_at
FROM categories c
INNER JOIN users u ON u.id = c.user_id
WHERE c.id = 3;

-- 5. User B category ID 4 from the completed manual run.
-- Expected after PM30: one Food / EXPENSE row owned by User B.
-- Adjust the ID for a later run.
SELECT
    c.id,
    c.name,
    c.type,
    c.description,
    u.email AS owner_email,
    c.created_at,
    c.updated_at
FROM categories c
INNER JOIN users u ON u.id = c.user_id
WHERE c.id = 4
  AND u.email = 'phase4-user-b@example.com';

-- 6. Duplicate category detection grouped by user_id, name, and type.
-- The unique constraint is case-insensitive under utf8mb4_unicode_ci.
-- An empty result means no exact stored duplicates remain.
SELECT user_id, name, type, COUNT(*) AS duplicate_count
FROM categories
GROUP BY user_id, name, type
HAVING COUNT(*) > 1
ORDER BY user_id, name, type;
