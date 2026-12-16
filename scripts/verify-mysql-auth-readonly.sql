-- Read-only checks after a manual registration against an approved schema.
-- Replace the email literal. Do not run DDL.

SELECT id, name, email, role,
       CASE WHEN password LIKE '$2a$%' OR password LIKE '$2b$%' THEN 'bcrypt' ELSE 'not-bcrypt' END AS password_storage,
       CHAR_LENGTH(password) AS password_length
FROM users
WHERE email = 'phase3-manual@example.com';

SELECT COUNT(*) AS matching_users
FROM users
WHERE email = 'phase3-manual@example.com';