# Project status

## 2026-12-31 - Phase 8.1 CI and repository safeguards

Local development branch `feature/phase-8-1-ci-safeguards` starts at the Phase 7 merge. Hosted checks and the main ruleset await separate approvals.

## 2026-12-31 - Phase 7 release

- [PR #6](https://github.com/sudeepdandavati/expense-tracker-api/pull/6) merged into main as `ca2750a7f1709ae66cbd32ca42100b891e29a27b`. The tree matches the tested feature tip `169507b`. All five commits and the feature branch were retained.
- Published the annotated [v0.7.0 prerelease](https://github.com/sudeepdandavati/expense-tracker-api/releases/tag/v0.7.0) at the merge commit for development and portfolio use. [Post-merge Java CI](https://github.com/sudeepdandavati/expense-tracker-api/actions/runs/52966984336) and [tag Java CI](https://github.com/sudeepdandavati/expense-tracker-api/actions/runs/52967866343) passed.
- Phase 7 evidence below covers 1,051 combined backend passes, frontend lint and build, and Edge checks at five widths. Production infrastructure, versioned migrations, deployment secrets, staging, physical devices and comprehensive security and accessibility verification remain open.

## 2026-12-31 - Phase 7 review

Branch `feature/phase-7-frontend` at c69ea30 before review commits. Main remains eabc15e.

### Completed locally

- Verified a fresh backup and SHA256, restored independent recovery and rehearsal schemas and rehearsed modern inserts. Applied only the approved nullable legacy date change. Historical data, indexes and constraints matched recovery after startup and fixture cleanup. The transaction checksum changed from 3820233876 to 1391154302. The modern date remains mandatory.
- Passed the category lifecycle checks, including duplicate, invalid, cross-owner and referenced-record rejection. Removed disposable categories 19 and 20 and transaction 2. No live fixtures remain. The protected table counts are 3 users, 3 categories, 1 transaction and 0 expenses.
- Maven default run discovered 1,051 tests, passed 955 and skipped 96. Dedicated MySQL runs passed 6 auth, 22 category, 66 transaction and 2 dashboard tests with zero failures, errors or skips. Each test schema was empty after its suite. Live rows matched recovery again.
- Edge exercised the production frontend against a loopback Spring Boot H2 instance. Protected redirects, registration, login, navigation, category and transaction CRUD, invalid amount, dashboard amounts, simulated category API failure and sign-out passed. Checked document overflow at 360, 390, 768, 1024 and 1440 px. No horizontal document overflow was detected.
- Fixed numeric amount serialization after reproducing HTTP 400. Filter and form category choices now use independent type selections. Added accessible names and transaction dialog feedback.
- Lint and production build passed. Entry JavaScript fell from 827.25 KB to 343.31 KB and gzip from 243.28 KB to 110.86 KB. The lazy dashboard chunk is 459.76 KB. Splitting defers downloads and does not reduce total code.
- npm production audit reported zero vulnerabilities. OWASP Dependency-Check examined 50 dependencies with zero findings using the December 15 NVD cache and OSS Index disabled. This is a limited snapshot.
- Kept the explicit DAO provider. AuthenticationConfig wires the user service and encoder directly into the provider and ProviderManager. Successful authentication tests support retaining this configuration.

### Local handoff and remaining work

- Four local commits approved for database mapping, frontend fixes, route splitting and documentation. Local workflows passed. Push, merge and deployment require separate approval.
- Refresh backend advisory data before release. Run staging checks with actual TLS, proxy, secret injection and schema validation. The repository still defaults to Hibernate update. Versioned migration tooling is pending review.
- Edge checks used viewport emulation and DOM measurements. Physical devices, other browsers, screen readers and a full keyboard audit remain unverified. Transaction search is page-local.
- The live backend was started with a process-level validation override. The production build was verified separately on H2. No additional live transaction tests are authorized.
