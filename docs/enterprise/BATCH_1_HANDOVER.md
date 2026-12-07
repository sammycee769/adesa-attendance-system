# HQ–Home Batch 1

Batch 1 adds the HQ–Home identity, scoped recruitment, public careers integration, and persistent notifications. The release candidate is local. A production release requires explicit approval.

## Behaviour

- The staff application uses the ADESA HQ – Home name across sign-in, navigation, account emails, attendance PDFs, and asset reports. Existing URLs, session authentication, device binding, and geolocation checks carry forward.
- Administrators manage recruitment access by subsidiary. Granted staff can manage vacancies, screen applicants, schedule interviews, send candidate messages through the configured HR mailbox, and export authorised records. An applicant cannot submit to a draft, closed, archived, future, or expired vacancy. An existing application prevents moving its vacancy across subsidiaries.
- Holdings can show published vacancies across the group. Energy and Media adapters scope vacancy selection and applications to their respective subsidiaries. ADESA Solutions and ADESA Distribution vacancies can appear on Holdings, with separate adapters pending until their website projects and domains are verified.
- Public applicants can submit without an account. Each accepted application records the notice version, submitted answers, reference, and CV. A uniqueness constraint prevents repeated applications using the same email for the same vacancy.
- The public backend checks the gateway credential and applies rate limits before reading an application. Both the website and the backend bound request size. CVs are checked as PDF or DOCX, encrypted with a per-application authenticated envelope, and quarantined. A complete clean scanner response unlocks downloads to authorised staff. A rejected file is inaccessible, and an unavailable scanner leaves the file quarantined for retry. Downloads use a private, non-cacheable attachment endpoint and leave an audit record.
- The notification bell and inbox track unread messages, search and filter history, link to authorised records, and use authenticated SSE with a polling fallback. Preferences cover sound, volume, categories, desktop notifications, email, and muting. The browser uses a shared IndexedDB claim to avoid duplicate sounds across tabs.
- Recruitment submissions queue candidate and internal messages, and publish in-app events in the same database transaction. The worker tracks the provider response separately, retries a confirmed connection failure, and leaves an ambiguous provider result for review. Internal recipients are reauthorised at send time. CVs are not attached. Existing payment, contract, attendance, asset, and administrative events feed the inbox without replacing their existing email jobs.

## API and schema

| Surface | Methods and paths |
| --- | --- |
| Public website gateway | `GET /api/recruitment/vacancies`, `GET /api/recruitment/vacancies/{id}`, `POST /api/recruitment/vacancies/{id}/applications` |
| Public backend | The same operations under `/api/v1/recruitment/public`, guarded by the website gateway key |
| Recruitment staff | Under `/api/v1/recruitment`, access and grants, vacancies, paginated applications, private CV attachments, CSV export, status, notes, interviews, and communications |
| Notifications | `GET /api/v1/notifications`, `GET /stream`, `GET /preferences`, `PUT /preferences`, `POST /read-all`, and `POST /{id}/read` under that prefix |

V23 creates `enterprise_private` for vacancies, applications, permissions, CVs, history, notes, interviews, the email outbox, public request limits, notification records and preferences, and bridge deduplication. Forced PostgreSQL row-level security restricts the notification and preference tables even for their owner. Use a non-superuser application account without `BYPASSRLS`. The verified release order includes production vendor migration V22.1 before V23.

## Configuration

| Component | Settings |
| --- | --- |
| Home feature flags | `enterprise.enabled` and `enterprise.recruitment.enabled` |
| Public backend and stored CVs | `enterprise.recruitment.public-key`, `enterprise.recruitment.encryption-key` (a protected base64-encoded 32-byte key), and optional `enterprise.recruitment.max-cv-bytes` |
| ClamAV | `enterprise.recruitment.scanning.enabled`, `enterprise.recruitment.scanning.host`, and `enterprise.recruitment.scanning.port` |
| Outbox | Dedicated HR SMTP or Zoho credentials, `enterprise.mail.enabled`, and separate `enterprise.mail.live-approved` approval |
| Careers websites | `RECRUITMENT_ENABLED`, `RECRUITMENT_SITE`, `RECRUITMENT_BACKEND_URL`, `RECRUITMENT_PUBLIC_ORIGIN`, and `RECRUITMENT_GATEWAY_KEY` matching the backend key |

Use the verified reverse-proxy boundary before enabling `RECRUITMENT_TRUST_PROXY`. By default the gateway uses a shared rate-limit bucket. No environment values belong in Git or the handover.

The corresponding Home environment names are `ENTERPRISE_ENABLED`, `ENTERPRISE_RECRUITMENT_ENABLED`, `ENTERPRISE_RECRUITMENT_PUBLIC_KEY`, `ENTERPRISE_RECRUITMENT_ENCRYPTION_KEY`, `ENTERPRISE_RECRUITMENT_MAX_CV_BYTES`, `ENTERPRISE_RECRUITMENT_SCANNING_ENABLED`, `ENTERPRISE_RECRUITMENT_SCANNING_HOST`, `ENTERPRISE_RECRUITMENT_SCANNING_PORT`, `ENTERPRISE_MAIL_ENABLED`, and `ENTERPRISE_MAIL_LIVE_APPROVED`.

Recruitment's sender is `ridwan@adesahq.com`. Provision delivery using the HR mailbox's authorised account. For Zoho, the dedicated variables are `ENTERPRISE_RECRUITMENT_ZOHO_DATA_CENTER`, `ENTERPRISE_RECRUITMENT_ZOHO_MAIL_ACCOUNT_ID`, `ENTERPRISE_RECRUITMENT_ZOHO_CLIENT_ID`, `ENTERPRISE_RECRUITMENT_ZOHO_CLIENT_SECRET`, and `ENTERPRISE_RECRUITMENT_ZOHO_REFRESH_TOKEN`. The application leaves recruitment mail queued when HR credentials are missing. Account recovery and existing operational mail continue to use their original settings. Use the generated `.enterprise-demo/interview-email-preview.html` to review the actual template with a fictional recipient.

Run `python3 scripts/provision_zoho_oauth.py --recruitment` in a private workstation terminal with the HR mailbox's Zoho region, OAuth client ID and secret, and a fresh Self Client authorization code obtained under Ridwan's account. Authorize `ZohoMail.accounts.READ` for mailbox matching and `ZohoMail.messages.CREATE` for sending. The helper verifies the mailbox and writes the dedicated settings to the Git-ignored, owner-only `.env.zoho-recruitment-render`. Import the settings privately into the production backend's Render Environment. The helper does not enable delivery. Confirm the approved release and candidate outbox contents before enabling live recruitment mail.

The owner paused live HR email setup on 7 December 2026. The review step and dedicated sender configuration are ready locally. On resumption, obtain a fresh Zoho code as Ridwan, run the provisioning helper, import the dedicated HR settings privately, and verify an approved internal test before enabling applicant delivery.

## Source and verification baselines

The Batch 1 changes are on local branch `enterprise-platform-local-20261127` in all four repositories. The public adapters are HQ `57d1204`, Energy `733e5b8`, and Media `468f269`. The branch commits contain the enterprise changes. Existing campaign, vendor, and unrelated site edits remain outside those commits.

The combined backend was built on verified production revision `fcc54c9`. The combined staff frontend used the saved source of production deployment `dpl_CoktRU7jvJMyq7TbWu8WM9ECrp3a`, and the Holdings build used production revision `a5d54cd`. The local Energy and Media checkpoints were used for their adapter verification. Reconfirm the current serving revisions before preparing any approved production promotion.

PostgreSQL 16 verified 24 migrations and 60 application SQL statements, including forced recipient isolation, notification and mail deduplication, scan retry eligibility, and preference validation. The combined Spring Boot package succeeded with 211 tests passed and 15 skipped, using the suite that can run in the sandbox. The unfiltered backend run identified 15 Docker-dependent test classes that could not start with this session's Docker access.

The HQ–Home production-mode frontend build and all 138 frontend tests passed. The Holdings Next.js build and six careers gateway tests passed. Energy and Media completed local Next.js verification with an offline font fixture after their standard builds failed in the sandbox. Their regular production builds still require a network-enabled environment. Holdings and Energy scoped lint passed. Media's installed ESLint/Ajv combination fails during initialization.

## Isolated demo and acceptance

From adjacent `Adesa-home` and `Adesa-hq` checkouts, start the dedicated demo from Home with `python3 scripts/enterprise-demo.py start`. It uses PostgreSQL 16, an isolated loopback database, synthetic accounts and fixtures, and disabled live mail. From HQ run `node scripts/enterprise-demo-check.mjs` with Playwright Chromium installed. The script checks the submission journey, duplicate prevention, private CV access, subsidiary restrictions, notifications, and responsive layout. It saves screenshots and a synthetic PDF under Home's `docs/enterprise/demo/screenshots`. Stop with `python3 scripts/enterprise-demo.py stop` from Home.

The standalone Batch 1 preview uses the real frontend components with fictional responses. The HQ, Energy, and Media tabs demonstrate their respective site fonts and background colours on both vacancies and applications. The notification dropdown closes after a successful mark-all-read request and returns focus to the bell.

The preview supports creating and publishing a vacancy, submitting a fictional application with a sample CV, and reviewing it in Recruitment. New submissions demonstrate the quarantine state. Fictional Ada's sample CV illustrates the clean download path. Interview scheduling stores a future date, duration, venue or meeting link, and optional joining instructions. The screen shows the device time zone. Saving records the interview, changes the application status, and queues an email. Meeting links come from the organiser. The preview simulates the queue and keeps edits in the current browser session.

Use **Review email** after entering an interview slot. The private preview endpoint uses the candidate's authorised record and returns the proposed From, To, subject, message, appointment details and sign-off without scheduling or queuing anything. Staff can edit the subject, message and sign-off. Update the appointment itself through **Edit interview details**. **Schedule and queue invitation** commits the appointment and uses the edited text with appointment details generated from the saved slot.

Run the complete backend `mvn -B -f backend/pom.xml test` in a Docker-enabled environment. The managed sandbox rejects loopback sockets and Docker access. The demo and screenshot journey cannot run there. The PostgreSQL standalone script `python3 scripts/enterprise-sql-check.py` checks migrations and notification isolation without sockets.

## Approved release and rollback

1. Verify the exact latest backend, staff frontend, and public website production versions. Apply only the Batch 1 commits to those baselines. Confirm recent recoverable backups, the Flyway baseline and V23 on an isolated restore, the restricted database account, approved CV storage and scanner connectivity, and the existing vendor permissions.
2. Stage the backend and website builds with live mail disabled. Verify attendance/device and geolocation regressions, recurring payment and contract reminders, approved staff scopes, submission and CV handling, SSE/polling, and the browser journey on isolated data. Confirm the production domains and gateway configuration before promotion.
3. Enable the approved recruitment and notification features only after the staged checks pass. Treat provider mail activation as a separate approval and verify acceptance and duplicate protection before enabling it.
4. If rollback is needed, disable the enterprise, recruitment and mail flags and restore the previous application deployments. Keep the additive V23 schema, recorded applications, CV encryption key, and outbox history available for reconciliation. Resolve any in-flight mail with the provider before retrying.
