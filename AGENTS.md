# Working on Expense Tracker

- Use the existing Maven Wrapper, Java 17 and the frontend npm lockfile. See README.md for startup and PROJECT_STATUS.md for the last verified state.
- Inspect git status first. Preserve local edits and the named category ownership foreign key. Obtain approval before commits, pushes, merges, deployment or live database changes.
- Keep credentials, tokens, password hashes, dumps and financial data out of Git and terminal output. Use masked prompts or a secret manager.
- Inspect profiles and cleanup code before tests. Default integration tests require in-memory H2. Run MySQL suites separately on the exact empty schemas allowed by their safety initializers. Never relax the safety checks.
- Preserve existing backups and recovery databases. Rehearse any schema change on an isolated restore. Compare values with null-safe equality, including legacy transaction fields.
- Run frontend lint and build after edits. Verify API data types, ownership, keyboard labels, narrow layouts, errors and empty states. Record test counts and limitations in PROJECT_STATUS.md.
