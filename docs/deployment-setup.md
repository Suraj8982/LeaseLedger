# Putting LeaseLedger online for $0

The one-time setup for the live site. Everything here is a free plan or within an always-free allowance. Afterwards, every push to `main` that passes CI deploys itself.

| Piece | Where | Cost |
|---|---|---|
| Web app | AWS S3 + CloudFront | CloudFront always-free allowance; S3 under one cent a month |
| API | Render, free web service (Docker) | Free; sleeps after about 15 minutes without visitors |
| Database | Neon, free PostgreSQL | Free |
| Photos, queue | Your existing S3 bucket and SQS queue | Always-free allowance / under one cent |
| Email | Written to the API's log | Free |

**Two rules for the AWS account,** so it never charges you:

- Never enable **AWS WAF** (CloudFront offers it during setup; it is paid), and never create EC2, RDS, NAT gateways, load balancers or Elastic IPs.
- Keep a **zero-spend budget**: Billing and Cost Management → Budgets. If your existing budget isn't the "Zero spend budget" template, create one. It emails you the moment spending goes above $0.01.

Free plans change. Check Render's and Neon's pricing pages when you sign up, and don't enter a card where it isn't required.

Work through the steps in order: some need a value from an earlier step. Keep a note of the values marked **📋 Note**.

---

## 1. The database on Neon

1. Go to **neon.tech** and sign up with your GitHub account. Choose the **Free** plan.
2. Create a project:
   - **Name:** `leaseledger`
   - **PostgreSQL version:** 16 (the version used everywhere else in this project)
   - **Region:** AWS Asia Pacific (Singapore), close to Render's Singapore region
3. On the project dashboard, click **Connect**. Turn **Connection pooling off**: Flyway and Hibernate want a direct connection.
4. It shows a connection string like:

   ```
   postgresql://neondb_owner:AbC123xyz@ep-cool-name-a1b2c3.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
   ```

   Split it into three values:

   | 📋 Note | From the example |
   |---|---|
   | `LEASELEDGER_DB_URL` | `jdbc:postgresql://ep-cool-name-a1b2c3.ap-southeast-1.aws.neon.tech/neondb?sslmode=require` (add `jdbc:`, drop the user and password) |
   | `LEASELEDGER_DB_USER` | `neondb_owner` |
   | `LEASELEDGER_DB_PASSWORD` | `AbC123xyz` |

   `sslmode=require` matters: the database is on the internet, so the connection must be encrypted.

No tables to create: Flyway creates them when the API first starts.

## 2. A second access key for Render

Render runs outside AWS, so the API there can't use an IAM role. It uses your least-privilege `leaseledger-dev` user, which can only touch `maintenance/` in the photo bucket and the notification queue.

Give Render its own key rather than reusing your laptop's: you can then switch off one without affecting the other.

1. IAM → Users → `leaseledger-dev` → **Security credentials** → **Create access key**.
2. Use case: **Application running outside AWS**. Description: `render`.
3. **📋 Note** the access key ID and secret. The secret is shown only once.

Also make sure the user's policy has the SQS statement from [manual-testing.md](manual-testing.md) step 1 (send, receive and delete on `leaseledger-notifications`).

## 3. The web app's bucket and CloudFront

### 3a. A bucket for the website

S3 → **Create bucket**:

- **Name:** `leaseledger-web-` followed by something of yours, e.g. `leaseledger-web-suraj` (names are global)
- **Region:** Asia Pacific (Mumbai) ap-south-1
- **Block all public access:** leave it **on**. Only CloudFront will read this bucket.

**📋 Note** `WEB_BUCKET` = the bucket name.

### 3b. The CloudFront distribution

CloudFront → **Create distribution**. The console's layout changes over time; these are the settings that matter:

- **Origin:** your `leaseledger-web-...` bucket (choose the S3 bucket, not a "website endpoint")
- **Origin access:** **Origin access control settings (recommended)** → create a new control with the defaults
- **Viewer protocol policy:** Redirect HTTP to HTTPS
- **Web Application Firewall (WAF):** **Do not enable security protections** (WAF is paid)
- **Default root object:** `index.html`
- **Pricing:** if the console offers pricing plans, choose the **Free** plan; otherwise leave the default pay-as-you-go, where this traffic stays inside the always-free allowance

Create it. Then:

1. The console shows a banner with a **bucket policy** for the origin access control. **Copy policy**, open the bucket → Permissions → Bucket policy → Edit, paste, save. Without this, CloudFront gets "Access Denied".
2. Distribution → **Error pages** → **Create custom error response**, twice:
   - HTTP error code **403** → Customize response: Yes → Response page path `/index.html` → HTTP response code **200**
   - The same for **404**

   This is what lets `/leases/7` work when someone opens or refreshes it: the bucket has no file by that name, so CloudFront returns `index.html` and React Router shows the right page.
3. **📋 Note** the distribution's **domain name** (`d1234abcd.cloudfront.net`) and **ID** (`E1ABC2DEF3GHIJ`).

### 3c. Let the web app upload photos

The live web app is a new origin, so the photo bucket must allow it too. `leaseledger-bucket-1` → Permissions → CORS → Edit:

```json
[
  {
    "AllowedOrigins": ["http://localhost:5173", "https://d1234abcd.cloudfront.net"],
    "AllowedMethods": ["PUT", "GET"],
    "AllowedHeaders": ["*"]
  }
]
```

with your own CloudFront domain.

## 4. Let GitHub Actions deploy without stored keys (OIDC)

GitHub can prove to AWS "this is a workflow run from Suraj8982/LeaseLedger on branch main". AWS then hands out credentials that last minutes. No AWS key is ever stored in GitHub.

### 4a. Trust GitHub as an identity provider

IAM → **Identity providers** → **Add provider**:

- **Type:** OpenID Connect
- **Provider URL:** `https://token.actions.githubusercontent.com`
- **Audience:** `sts.amazonaws.com`

### 4b. The deploy role

IAM → **Roles** → **Create role**:

1. **Trusted entity:** Web identity → provider `token.actions.githubusercontent.com` → audience `sts.amazonaws.com`.
2. **GitHub organization:** `Suraj8982`. **Repository:** `LeaseLedger`. **Branch:** `main`.
3. Skip adding managed policies. Name it `leaseledger-github-deploy` and create it.
4. Open the role → **Add permissions** → **Create inline policy** → JSON, with your bucket, account number and distribution ID:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "s3:ListBucket",
      "Resource": "arn:aws:s3:::YOUR-WEB-BUCKET"
    },
    {
      "Effect": "Allow",
      "Action": ["s3:PutObject", "s3:DeleteObject"],
      "Resource": "arn:aws:s3:::YOUR-WEB-BUCKET/*"
    },
    {
      "Effect": "Allow",
      "Action": "cloudfront:CreateInvalidation",
      "Resource": "arn:aws:cloudfront::YOUR-ACCOUNT-ID:distribution/YOUR-DISTRIBUTION-ID"
    }
  ]
}
```

Name it `deploy-web`. Then check the role's **Trust relationships** tab. The condition must name the repository and branch, like this:

```json
"token.actions.githubusercontent.com:sub": "repo:Suraj8982@76249575/LeaseLedger@1460467378:ref:refs/heads/main"
```

Without that line, any GitHub repository could use your role.

The numbers are the account's and repository's permanent IDs (`curl https://api.github.com/repos/Suraj8982/LeaseLedger` shows both). GitHub includes them in the identity it presents, so a repository deleted and recreated under the same name gets a different identity. A trust policy with only the names, `repo:Suraj8982/LeaseLedger:...`, is refused with `Not authorized to perform sts:AssumeRoleWithWebIdentity`. That happened on the first deploy, and CloudTrail's `AssumeRoleWithWebIdentity` events showed the identity GitHub actually sent.

**📋 Note** `AWS_DEPLOY_ROLE_ARN` = the role's ARN (`arn:aws:iam::...:role/leaseledger-github-deploy`).

## 5. The API on Render

1. Go to **render.com** and sign up with your GitHub account.
2. **New** → **Blueprint** → connect GitHub and choose the **LeaseLedger** repository. Render reads [`render.yaml`](../render.yaml) and shows a service called `leaseledger-api` on the **free** plan.
3. It asks for the values marked `sync: false`:

   | Variable | Value |
   |---|---|
   | `LEASELEDGER_DB_URL`, `_USER`, `_PASSWORD` | From step 1 |
   | `LEASELEDGER_SQS_QUEUE_URL` | Your queue's URL from the SQS console |
   | `LEASELEDGER_CORS_ORIGINS` | `https://d1234abcd.cloudfront.net` (step 3b) |
   | `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | From step 2 |

   `LEASELEDGER_JWT_SECRET` is generated by Render. The others have fixed values in the file.

4. **Apply.** Render builds the Docker image and starts the API. The first build takes several minutes, and startup on the free plan's small CPU takes a few more.
5. When it shows **Live**, open `https://leaseledger-api-XXXX.onrender.com/actuator/health`. It should say `{"status":"UP"}`. **📋 Note** `API_URL` = that address without `/actuator/health`.
6. Service → **Settings** → **Deploy Hook** → copy. **📋 Note** `RENDER_DEPLOY_HOOK_URL`. Treat it like a password: anyone with it can start a deploy.

If Render asks for a card to use Blueprints, stop and tell me: the same service can be created as **New → Web Service** with these settings instead.

## 6. Tell GitHub the values

Repository → **Settings** → **Secrets and variables** → **Actions**.

**Secrets** tab → New repository secret:

| Name | Value |
|---|---|
| `RENDER_DEPLOY_HOOK_URL` | From step 5 |

**Variables** tab → New repository variable, four times:

| Name | Value |
|---|---|
| `API_URL` | `https://leaseledger-api-XXXX.onrender.com` |
| `WEB_BUCKET` | Your `leaseledger-web-...` bucket name |
| `CLOUDFRONT_DISTRIBUTION_ID` | From step 3b |
| `AWS_DEPLOY_ROLE_ARN` | From step 4b |

Secrets are hidden after saving and masked in logs. Variables aren't secret (the API address and bucket name are visible to anyone using the site anyway).

## 7. First deploy

Repository → **Actions** → **CI** → the latest run → **Re-run all jobs**, or push any commit.

Watch for two new jobs after the tests: **Deploy API to Render** and **Deploy web app to S3 and CloudFront**. When both are green, open `https://d1234abcd.cloudfront.net`.

The first visit after the API has been asleep waits while Render wakes it, possibly a few minutes on the free plan. After that it's quick until it sleeps again.

## 8. Check it works

1. Register a manager, add a property and a unit.
2. In another browser (or a private window), register a tenant.
3. As the manager, create a lease for the tenant's email.
4. As the tenant, report a problem and add a photo. Check it appears in `leaseledger-bucket-1` under `maintenance/`.
5. As the manager, resolve it. On Render → your service → **Logs**, you should see the email that would have been sent (`Email not sent (no mail server configured)`).

## If something goes wrong

| What you see | Likely cause |
|---|---|
| Render build fails | Read Render's build log; usually a typo in an environment variable name |
| Render deploy fails on the health check | The API couldn't start: a wrong database URL or password, or `sslmode=require` missing. The log names it |
| The web app says it cannot reach the API | `API_URL` is wrong, or the API is still waking up |
| Requests fail with a CORS error in the browser console | `LEASELEDGER_CORS_ORIGINS` on Render doesn't exactly match the CloudFront address (`https://`, no trailing slash) |
| CloudFront shows `AccessDenied` XML | The bucket policy from step 3b wasn't saved |
| Refreshing `/leases/7` shows `AccessDenied` or 404 | The custom error responses from step 3b are missing |
| Photo upload fails | The photo bucket's CORS rule (step 3c) doesn't include the CloudFront address |
| Deploy web app job: `Not authorized to perform sts:AssumeRoleWithWebIdentity` | The role's trust policy doesn't match `repo:Suraj8982/LeaseLedger:ref:refs/heads/main`, or the identity provider is missing |
| Deploy web app job: `AccessDenied` on S3 or CloudFront | The `deploy-web` inline policy has the wrong bucket, account or distribution |
| The deploy jobs are skipped | Expected until the variables in step 6 exist |

## 9. Card payments with Stripe (test mode)

Optional, and free: Stripe's test mode moves no money and needs no business verification. Without these settings the app simply hides "Pay online".

1. **Create a Stripe account** at stripe.com. Keep the dashboard in **Test mode** (the toggle near the top).

   Stripe has limited new sign-ups from some countries, India among them. If it won't let you continue, tell me: the same design works with another provider's sandbox.

2. **Copy the test secret key:** Developers → **API keys** → Secret key, starting `sk_test_`. The app refuses anything else.

3. **Register the webhook:** Developers → **Webhooks** → Add endpoint:
   - **Endpoint URL:** `https://leaseledger-api.onrender.com/api/payments/stripe/webhook`
   - **Events:** `checkout.session.completed` and `checkout.session.expired`. Check both are ticked: without the first, payments succeed in Stripe but the app never hears about them

   Then open the endpoint and reveal its **Signing secret**, starting `whsec_`.

4. **Render → leaseledger-api → Environment**, add:

   | Variable | Value |
   |---|---|
   | `STRIPE_SECRET_KEY` | The `sk_test_…` key |
   | `STRIPE_WEBHOOK_SECRET` | The `whsec_…` secret |
   | `LEASELEDGER_WEB_URL` | `https://day7qponw62sz.cloudfront.net` |

   Save; Render redeploys.

5. **Try it** as a tenant on the live site: open a pending invoice → **Pay online** → on Stripe's page use card `4242 4242 4242 4242`, any future expiry date, any CVC and any name. You come back to "Confirming your payment…", then "Payment received".

   - To see a decline, use `4000 0000 0000 0002`.
   - In Stripe → Developers → Webhooks → your endpoint, each delivery shows the response LeaseLedger gave (200).
   - If the API was asleep, the first delivery may time out; Stripe retries it automatically.
