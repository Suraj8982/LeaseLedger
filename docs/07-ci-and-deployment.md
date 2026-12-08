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

- Actions are referenced by major version (`actions/checkout@v4`). Security-strict teams pin each action to a full commit SHA, so a compromised tag can't change what runs.
- There's no branch protection: GitHub can be set to refuse merging a pull request until CI passes. That's a repository setting, not a file.

## Part 2: deployment, for $0

The project must cost nothing to host. The AWS account has no credits and no remaining 12-month free tier, so EC2 and RDS would be billed from the first hour. The deployment therefore uses AWS where AWS is free, and free plans elsewhere:

```mermaid
flowchart LR
    user[Browser] -->|HTTPS| cf[CloudFront]
    cf --> web[(S3: web app files)]
    user -->|HTTPS, JSON + JWT| api[API on Render, Docker]
    user -.->|PUT photo, presigned URL| photos[(S3: photos)]
    api --> db[(Neon PostgreSQL)]
    api --> photos
    api <--> sqs[[SQS queue]]
    gh[GitHub Actions] -->|tests pass on main| deploy{deploy}
    deploy -->|OIDC role| cf
    deploy -->|deploy hook| api
```

The setup steps are in [deployment-setup.md](deployment-setup.md).

### How a change reaches the live site

1. Push to `main`.
2. The backend tests and frontend build run (part 1).
3. Only if both pass, two deploy jobs start:
   - **API:** GitHub calls Render's deploy hook; Render builds the Docker image from `backend/Dockerfile` at that commit and swaps it in once `/actuator/health` answers.
   - **Web app:** GitHub builds the app with the live API's address, uploads it to the S3 bucket, and tells CloudFront to refresh `index.html`.

Render's own auto-deploy is off (`autoDeploy: false` in `render.yaml`), so a commit that fails its tests is never deployed.

### The Docker image

`backend/Dockerfile` has two stages. The first, with Maven and the full JDK, builds the jar; the second has only a Java runtime and the jar, runs as a non-root user, and contains no source code or build tools. Dependencies are downloaded in their own layer before the code is copied, so a code-only change rebuilds quickly.

### Making a Spring Boot app fit a free plan

Render's free plan gives 512 MB of memory and a tenth of one CPU. The image was run locally under exactly those limits (`docker run --memory=512m --cpus=0.1`):

| JVM settings | Startup | Memory |
|---|---|---|
| Heap sized to the container, serial garbage collector | 538 s | 326 MB |
| Plus `-XX:TieredStopAtLevel=1 -XX:CICompilerCount=1` | **229 s** | 257 MB |

The second line keeps the JIT compiler to its quick first tier, so far less CPU goes into optimising code during startup. The cost is lower peak performance, which this app never needs. Docker enforces the CPU limit strictly; Render may allow short bursts, so real startup may be faster.

Other settings in the image and config:

- `-XX:MaxRAMPercentage=60` sizes the heap from the container's memory limit rather than the host's, leaving room for everything outside the heap.
- `server.port: ${PORT:8080}`, because platforms like Render choose the port.
- `server.forward-headers-strategy: framework`, so the app trusts the platform proxy's `X-Forwarded-*` headers and knows the original request was HTTPS.

### Deploying without stored AWS keys

The web deploy job never sees an AWS access key. It asks GitHub for a short-lived OpenID Connect token that says "a run of Suraj8982/LeaseLedger on main". AWS checks that claim against the `leaseledger-github-deploy` role's trust policy and returns credentials that last minutes. The role can only write to the website bucket and refresh one CloudFront distribution.

The API on Render is the exception: it runs outside AWS, so it can't use a role and holds an access key. That key belongs to the least-privilege `leaseledger-dev` user (photos and the queue only), is stored as a Render secret, and is separate from the laptop's key so either can be switched off alone.

### Trade-offs of the $0 setup

- **The API sleeps** after about 15 minutes without visitors. The next visitor waits while it starts, possibly a few minutes.
- **Scheduled jobs run only while it's awake.** They run at a fixed time of day, so if the API is asleep then, that day's run is skipped. The next run that does happen picks up what was missed.
- **Emails go to the log,** not to inboxes.
- **Free plans can change.** If Render or Neon stop being free, the same Docker image runs on any container host, and any PostgreSQL works.
- **With a budget,** the natural setup would be the API on ECS or EC2 with an IAM role, RDS with automated backups, the API behind the same CloudFront address, and SES for email.
