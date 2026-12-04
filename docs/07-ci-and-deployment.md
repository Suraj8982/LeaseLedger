# Milestone 7: continuous integration and deployment

## Part 1: CI with GitHub Actions

Every push to `main` and every pull request runs [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) on GitHub's servers. Results appear in the repository's **Actions** tab, as a ✓ or ✗ next to each commit, and as the badge at the top of the README.

### What runs

Two jobs, in parallel, each on a fresh Ubuntu machine:

| Job | Steps | Takes |
|---|---|---|
| **Backend tests (PostgreSQL)** | Start PostgreSQL 16 as a service container → install Java 17 → `mvn verify` with the database URL pointed at it | A few minutes |
| **Frontend build** | Install Node 22 → `npm ci` → `npm run build` (type-check and production build) | About a minute |

### Decisions

**The tests run against real PostgreSQL, not H2.** On a laptop the fast default is the in-memory H2 database. CI is where speed matters less than realism, and milestone 4 showed H2 can hide real problems (the time zone bug). The workflow starts a PostgreSQL 16 *service container* and passes its URL to Maven, the same way you can run the suite against the Docker Compose database locally.

**Docker is already on GitHub's runners,** so the Testcontainers tests (S3 and SQS against LocalStack) run unchanged. No mocking needed in CI.

**`npm ci`, not `npm install`.** `npm ci` installs exactly what `package-lock.json` records and fails if the lock file and `package.json` disagree. A build on the CI machine is therefore the same build as on a laptop, and a forgotten lock-file update is caught.

**Least privilege.** `permissions: contents: read` means the workflow can read the code and nothing else: it can't push, change settings or publish packages. If a dependency in the build were ever compromised, it would get a read-only token.

**Caching.** Maven's downloaded dependencies and npm's package cache are kept between runs, keyed on `pom.xml` and `package-lock.json`. The first run downloads everything; later runs reuse it.

**Cancel superseded runs.** If you push twice in quick succession, the run for the older push is cancelled (`concurrency`), so no time is spent testing code that's already been replaced.

**Failure reports.** If the backend tests fail, the Surefire reports are uploaded and can be downloaded from the run's page for 7 days.

### What it doesn't do yet

- It doesn't deploy. That is part 2.
- Actions are referenced by major version (`actions/checkout@v4`). Security-strict teams pin each action to a full commit SHA, so a compromised tag can't change what runs.
- There's no branch protection: GitHub can be set to refuse merging a pull request until CI passes. That's a repository setting, not a file.

## Part 2: deployment to AWS

Not built yet.
