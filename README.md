# LeaseLedger

[![CI](https://github.com/Suraj8982/LeaseLedger/actions/workflows/ci.yml/badge.svg)](https://github.com/Suraj8982/LeaseLedger/actions/workflows/ci.yml)

A rent and property management web app. Property managers list their buildings and units, sign tenants onto leases, and track what has been paid. Tenants see what they owe and report maintenance problems with photos.

I built it around how renting works in the UAE, where a year's rent is agreed up front and usually paid in one to twelve post-dated cheques. Somebody has to work out the schedule, know which payments have cleared, and chase the ones that haven't. That is the job this does.

**Live demo:** https://day7qponw62sz.cloudfront.net (register as a manager, or as a tenant in a second browser). The API runs on a free plan that sleeps when idle, so the first request after a quiet spell can take a minute or two while it wakes up.

**Status:** the backend API, notification worker, React web app and card payments (Stripe, test mode) are built and tested; the app is deployed. See [Roadmap](#roadmap).

## What works today

- Sign up and log in as a manager or tenant (JWT, role-based access)
- Managers create properties and units, and see occupancy counts per property
- Creating a lease generates the full payment schedule as invoices, plus a deposit invoice
- Record payments, filter invoices by pending / overdue / paid, end a lease early
- Tenants raise maintenance requests; managers move them through open → in progress → resolved
- Photos upload straight from the client to S3 using presigned URLs
- Tenants pay invoices by card through Stripe Checkout (test mode); a signed webhook marks the invoice paid
- Tenants get emails before rent is due, weekly while it's overdue, when their lease ends, and when a maintenance request is updated
- Leases past their end date are closed automatically and the unit freed

## Parts I'd point a reviewer at

**Two people leasing the same unit at once.** "Check the unit is vacant, then create the lease" is a race. [`LeaseConcurrencyTest`](backend/src/test/java/com/leaseledger/lease/LeaseConcurrencyTest.java) fires 8 requests for one unit from 8 threads and expects exactly one to win. Without the row lock in [`UnitRepository`](backend/src/main/java/com/leaseledger/property/UnitRepository.java) all 8 succeed. I checked that by deleting the lock and watching the test fail.

**Splitting rent without losing a fil.** AED 100,000 in 6 instalments is 16,666.666… each. Round each one to the nearest fil and the tenant gets billed 100,000.02. [`RentSchedule`](backend/src/main/java/com/leaseledger/lease/RentSchedule.java) rounds down and puts the remainder on the last instalment, so the invoices always add up to the contract. It also keeps a lease that starts on the 31st from drifting to the 28th after February.

**Uploads that don't go through the API.** The server signs a short-lived URL for one specific object key and the client PUTs the file to S3 itself. The server then asks S3 whether the file really exists and how big it is before saving anything, because "I uploaded it" from a client isn't evidence. See [`MaintenancePhotoService`](backend/src/main/java/com/leaseledger/maintenance/MaintenancePhotoService.java).

**Manager A can't read manager B's data.** A role check isn't enough when two users share a role. Every lookup includes the owner in the query itself, and someone else's record returns 404, not 403, so ids can't be probed.

**Emails that can't be lost or doubled.** A status change and the email about it are written in the same database transaction (an outbox table), then moved to SQS by a background publisher. The worker records what it has sent, so a message the queue delivers twice is emailed once, and a message that can't be sent stays on the queue and is retried. I checked the retry against the real queue by stopping the mail server mid-run. See [docs/05](docs/05-reminders-and-notifications.md).

**Card payments where the browser is never trusted.** "Pay online" sends the tenant to Stripe's hosted page, so card numbers never touch this code. The invoice is marked paid by Stripe's server-to-server webhook, whose HMAC signature, timestamp and amount are all checked, and each event id is recorded so a redelivered event is applied once. If a webhook goes missing, the next attempt to pay asks Stripe first, so nobody is charged twice. Live keys are refused at startup. See [docs/08](docs/08-card-payments.md).

**What broke on real PostgreSQL.** The tests were green on in-memory H2. The first run against PostgreSQL in Docker couldn't even connect: the driver sends the JVM's time zone name, Windows calls India `Asia/Calcutta`, and PostgreSQL 16 rejects that legacy name. The app now runs in UTC and keeps a separate, configured clock for business dates. Details in [docs/04](docs/04-maintenance-and-file-uploads.md).

**What the tests missed and a person didn't.** Testing by hand against the running app, a tenant calling a manager-only endpoint got 401 instead of 403. The automated tests use MockMvc, which skips the real server's internal forward to `/error`; that forward ran without the user's login and was rejected. [`ForbiddenOverRealHttpTest`](backend/src/test/java/com/leaseledger/security/ForbiddenOverRealHttpTest.java) now checks status codes through a real HTTP server.

## Architecture

```mermaid
flowchart LR
    client[Client] -->|JSON + JWT| api
    client -.->|PUT photo via presigned URL| s3[(S3 bucket)]
    subgraph api[Spring Boot API]
        direction TB
        sec[Security filter] --> ctl[Controllers] --> svc[Services] --> repo[Repositories]
    end
    repo --> pg[(PostgreSQL)]
    svc -->|sign URLs, check uploads| s3
    pg -.->|outbox publisher| sqs[[SQS queue]]
    sqs --> worker[Notification worker] --> mail[Mail server]
    svc -->|create checkout| stripe[Stripe]
    stripe -.->|signed webhook| ctl
    client -.->|pays on Stripe's page| stripe
```

One deployable service, split into feature packages (`auth`, `user`, `property`, `lease`, `maintenance`, `payment`, `notification`, `storage`). I chose that over microservices deliberately: creating a lease has to update the unit and write a dozen invoices atomically, which is one database transaction here and a saga anywhere else. The piece that genuinely benefits from being separate, sending email, sits behind a queue and can run as its own process.

## Stack

| | |
|---|---|
| Language / framework | Java 17, Spring Boot 3.4, Spring Security, Spring Data JPA |
| Database | PostgreSQL 16, schema managed with Flyway |
| AWS | S3 and SQS (SDK v2), LocalStack for local development |
| Payments | Stripe Checkout and webhooks (test mode) |
| Email | Spring Mail over SMTP, Mailpit for local development |
| Tests | JUnit 5, MockMvc, Testcontainers |
| Frontend | React 19, TypeScript, Vite, React Router, TanStack Query |
| Tooling | Maven, npm, Docker, Docker Compose, GitHub Actions |
| Hosting | S3 and CloudFront (web app), Render (API), Neon (database) |

## Running it

You need Java 17 and Maven. Docker is optional for a first look.

**Fastest, no Docker.** In-memory database; everything works except photo upload.

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

**With PostgreSQL, a local S3 and SQS, and a mail catcher.**

```bash
docker compose up -d
```

Then start the app without a profile, with these set:

| Variable | Value |
|---|---|
| `LEASELEDGER_JWT_SECRET` | Base64 string of at least 32 bytes (`openssl rand -base64 32`) |
| `LEASELEDGER_AWS_ENDPOINT` | `http://localhost:4566` |
| `LEASELEDGER_NOTIFICATIONS_ENABLED` | `true` (optional: sends email) |
| `LEASELEDGER_SQS_QUEUE_URL` | `http://localhost:4566/000000000000/leaseledger-notifications` |
| `SPRING_MAIL_HOST` / `SPRING_MAIL_PORT` | `localhost` / `1025` |

Emails show up in Mailpit at http://localhost:8025.

**Against a real S3 bucket.** Leave `LEASELEDGER_AWS_ENDPOINT` unset, set `LEASELEDGER_S3_BUCKET` and `AWS_REGION`, and have AWS credentials available the usual way (`aws configure`, or an instance role). No keys go in this repo.

**The web app.** With the API running:

```bash
cd frontend
npm install
npm run dev
```

Then open http://localhost:5173 and create a manager account.

A first request to the API directly:

```bash
curl -X POST localhost:8080/api/auth/register -H "Content-Type: application/json" \
  -d '{"email":"manager@example.com","password":"correct-horse","fullName":"Demo Manager","role":"MANAGER"}'
```

Send the returned `accessToken` as `Authorization: Bearer <token>` on everything else.

## API

| Area | Endpoints |
|---|---|
| Auth | `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/users/me` |
| Properties | `GET, POST /api/properties`, `GET, PUT, DELETE /api/properties/{id}` |
| Units | `GET, POST /api/properties/{id}/units`, `PUT, DELETE /api/properties/{id}/units/{unitId}` |
| Leases | `GET, POST /api/leases`, `GET /api/leases/{id}`, `POST /api/leases/{id}/terminate` |
| Invoices | `GET /api/invoices?filter=OVERDUE`, `GET /api/invoices/{id}`, `POST /api/invoices/{id}/mark-paid` |
| Maintenance | `GET, POST /api/maintenance-requests`, `GET /api/maintenance-requests/{id}`, `POST .../{id}/status` |
| Photos | `POST .../{id}/photos/upload-url`, `POST .../{id}/photos` |
| Card payments | `GET /api/payments/config`, `POST /api/invoices/{id}/checkout`, `POST /api/payments/stripe/webhook` (Stripe-signed) |

Errors come back as RFC 9457 problem details. Lists are paginated with `page` and `size`.

To try every endpoint, import [`postman/LeaseLedger.postman_collection.json`](postman/LeaseLedger.postman_collection.json) into Postman. The requests run in order, save the ids and tokens the next ones need, and check each response. [docs/manual-testing.md](docs/manual-testing.md) walks through it, including checking S3, SQS and the emails.

## Tests

```bash
cd backend
mvn test
```

94 tests. GitHub Actions runs all of them on every push, against a real PostgreSQL. Locally, most drive the whole application over HTTP against an in-memory database. The S3 and SQS tests start LocalStack in Docker through Testcontainers and are skipped if Docker isn't running. To run the suite against the PostgreSQL container instead:

```bash
mvn test -Dspring.datasource.url=jdbc:postgresql://localhost:5432/leaseledger \
  -Dspring.datasource.username=leaseledger -Dspring.datasource.password=leaseledger
```

## Roadmap

- [x] Users, roles, JWT login
- [x] Properties and units
- [x] Leases, rent schedules, invoices
- [x] Maintenance requests with photo upload
- [x] Rent reminders through SQS and a worker; closing leases that reach their end date
- [x] React app: manager dashboard and tenant portal
- [x] CI pipeline (GitHub Actions)
- [x] Live deployment: web app on S3 and CloudFront, API in Docker on Render, PostgreSQL on Neon, deployed by GitHub Actions after the tests pass
- [x] Card payments for invoices (Stripe Checkout, test mode)

## Known gaps

Things I know are missing or simplified, so nobody has to find them the hard way:

- No refresh tokens or logout; access tokens live for 60 minutes.
- Anyone can register as a manager. A real product would invite or approve them.
- Cheques and bank transfers are recorded by hand. No partial payments, no reversing a mistake.
- Card payments run in Stripe's test mode only, and a payment that needs refunding is flagged rather than refunded.
- On the live demo, emails are written to the server's log instead of being sent, and the daily reminder job runs only if the free server happens to be awake.
- The outbox publisher and the scheduled jobs assume a single running instance.
- Uploaded files are trusted to be the type they claim; the bytes aren't inspected.
- S3 and SQS are tested against LocalStack, which doesn't enforce bucket access rules; email only against Mailpit.

## Design notes

Longer write-ups of the decisions in each part, including the trade-offs:

1. [Foundation and authentication](docs/01-foundation-and-auth.md)
2. [Properties and units](docs/02-properties-and-units.md)
3. [Leases and invoices](docs/03-leases-and-invoices.md)
4. [Maintenance and file uploads](docs/04-maintenance-and-file-uploads.md)
5. [Reminders and notifications](docs/05-reminders-and-notifications.md)
6. [Frontend](docs/06-frontend.md)
7. [CI and deployment](docs/07-ci-and-deployment.md)
8. [Card payments](docs/08-card-payments.md)
