# Project status

## 2027-01-01 - JWT decompression mitigation

- Disabled decompression on the HS256 parser. Maven resolved jjwt-api, jjwt-impl and jjwt-jackson to 0.12.7. GHSA-j78m-9g88-c867 still lists this version as affected and lists no patched release.
- Java 17 Maven Wrapper default suite with H2 passed 957 of 1,053 tests with zero failures or errors. All 96 opt-in MySQL tests were skipped. Coverage includes authenticated requests, invalid signatures, expiration and rejection of compressed JWS and JWE inputs.

## 2026-12-31 - Phase 8.1 CI and repository safeguards

Local development branch `feature/phase-8-1-ci-safeguards` starts at the Phase 7 merge. Hosted checks and the main ruleset await separate approvals.

### Phase 8.1 local verification

- The only workflow, [Application CI](.github/workflows/ci.yml), now defines Backend CI and Frontend CI. Both run for main pull requests, main pushes and v-prefixed tags. Hosted execution, artifact inspection and check-name verification remain pending publication.
- Verified the Maven Wrapper with Java 17 and an isolated H2 database in a fresh copy. The final clean verify passed 955 tests, skipped 96 opt-in MySQL tests and reported zero failures or errors. No MySQL suite ran. The public report preparation step preserved outcomes across 56 XML files and omitted system properties and captured output.
- Fresh npm ci, lint and build passed on Node 24.12.0 and npm 11.6.2. Entry JavaScript remained 343.31 KB (110.86 KB gzip). Local actionlint 1.7.12 passed. Application sources and dependency manifests are unchanged. No new browser run.
- Read-only field and schema comparisons matched the Phase 7 recovery baseline with the documented legacy change. All four checksums matched. Eight backup digests and eight recovery schemas were verified.

### Dependency review on 2026-12-31

- npm audit returned zero findings at every severity for both production-only and full installs, including development dependencies.
- OWASP Dependency-Check 13.1.0 refreshed the copied cache with 10,521 NVD records. NVD was checked at 12:57:20 UTC with data last modified at 12:19:55 UTC. Default and test-inclusive reports contained 50 and 78 analyzed entries respectively, including bundled dependencies. Neither report identified a vulnerable direct or transitive version or a suppressed vulnerability.
- NVD, RetireJS and Known Exploited Vulnerabilities analyzers completed. No NVD key was provided and authenticated Sonatype OSS Index coverage was unavailable. The assessment covers the available feeds at scan time. Comprehensive security testing remains pending. No dependency changes or suppression rules were introduced.
- Next steps require approval for commits, branch publication and a PR. After observing both checks on GitHub, request separate approval for the [proposed main ruleset](README.md#proposed-main-ruleset). Main currently has no protection.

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
