# Testing the backend by hand with Postman

Every feature, tested the way a person would: the app running in IntelliJ, requests sent from Postman, and the results checked in Docker Desktop, the AWS console and the Mailpit inbox. No terminal needed.

| Tool | Used for |
|---|---|
| **IntelliJ** | Running the app, reading its log |
| **Docker Desktop** | Running PostgreSQL and Mailpit, stopping Mailpit for the outage test |
| **Postman** | Sending every request |
| **AWS console** | Creating the queue, seeing photos in S3 and messages in SQS |
| **Browser** | Mailpit inbox at http://localhost:8025, and opening photo links |

S3 and SQS are real AWS. The database is PostgreSQL in Docker on your laptop, and email goes to Mailpit, which catches everything so nothing reaches a real inbox.

---

## 1. One-time AWS setup

Skip what you've already done.

**The bucket:** `leaseledger-bucket-1` in Asia Pacific (Mumbai) `ap-south-1`, with public access blocked and the CORS rule. Already done.

**Two queues.** Log in to the console as your admin user, switch the region to **Mumbai (ap-south-1)**, open **SQS**, and create two **Standard** queues:

1. `leaseledger-notifications-dlq` with all settings left as default. Messages that fail too often end up here.
2. `leaseledger-notifications` with:
   - **Visibility timeout:** 60 seconds
   - **Dead-letter queue:** Enabled, choose `leaseledger-notifications-dlq`, **Maximum receives** 5

Open `leaseledger-notifications` and copy its **URL** from the Details section. You need it in step 3.

**Permission for the app user.** IAM → Users → `leaseledger-dev` → Permissions → your inline policy → Edit → JSON. Add this to the `Statement` list, with your 12-digit account number (top-right menu of the console):

```json
{
  "Effect": "Allow",
  "Action": ["sqs:SendMessage", "sqs:ReceiveMessage", "sqs:DeleteMessage"],
  "Resource": "arn:aws:sqs:ap-south-1:YOUR-ACCOUNT-ID:leaseledger-notifications"
}
```

Those are the only three SQS actions the app performs.

---

## 2. Start PostgreSQL and Mailpit

Open **Docker Desktop** → **Containers**. Expand the **leaseledger** group and start **leaseledger-postgres-1** and **leaseledger-mailpit-1** with their ▶ buttons. `localstack` isn't needed and can stay stopped.

Use the **Containers** page, not **Images**. Pressing Run on the `postgres` or `mailpit` *image* creates a brand-new container with a random name (like `sharp_banzai`) and none of the project's settings: PostgreSQL then refuses to start with "superuser password is not specified", and Mailpit runs but isn't reachable on port 8025. The project's containers get their password, ports and data volume from `docker-compose.yml`, and the containers in the `leaseledger` group already have them.

Check both are running:

- Mailpit: open http://localhost:8025 and you see an inbox.
- PostgreSQL: its row in Docker Desktop shows `5432:5432` in the Port(s) column and stays running.

If the `leaseledger` group isn't listed at all, the containers have never been created. Open `docker-compose.yml` in IntelliJ and click the ▶ in the gutter next to `postgres:` and `mailpit:`.

Docker Desktop doesn't restart these containers by itself after your computer restarts, so start them again each time before running the app. If they aren't running, the app fails at startup with "Connection to localhost:5432 refused".

---

## 3. Run the app in IntelliJ

Open the run configuration for `LeaseLedgerApplication` (top toolbar → the configuration name → **Edit Configurations**).

**Active profiles:** empty. The `local` profile would send S3 and SQS calls to LocalStack instead of AWS.

**Environment variables:** click the icon at the end of the field, and add:

| Name | Value |
|---|---|
| `LEASELEDGER_JWT_SECRET` | 32 random bytes, Base64-encoded. Generate it once with `openssl rand -base64 32` in Git Bash and keep it. Don't use a website to generate it: anyone who knows the secret can forge logins |
| `AWS_REGION` | `ap-south-1` |
| `LEASELEDGER_S3_BUCKET` | `leaseledger-bucket-1` |
| `LEASELEDGER_NOTIFICATIONS_ENABLED` | `true` |
| `LEASELEDGER_SQS_QUEUE_URL` | The queue URL you copied in step 1 |
| `SPRING_MAIL_HOST` | `localhost` |
| `SPRING_MAIL_PORT` | `1025` |

Make sure there is **no** `LEASELEDGER_AWS_ENDPOINT`. If it's set, uploads and messages go to LocalStack instead of AWS.

The database needs no settings: the defaults already point at the PostgreSQL container. Your AWS access key is not set here either; the app reads it from where `aws configure` saved it.

**Program arguments** (Modify options → Program arguments, if the field is hidden):

```
--leaseledger.notifications.publish-interval-ms=1000 "--leaseledger.jobs.rent-reminders-cron=0 * * * * *" "--leaseledger.jobs.lease-expiry-cron=30 * * * * *"
```

Normally the reminder job runs at 09:00 and the expiry job just after midnight. These arguments make them run every minute, so you can see them work. **Remove them when you've finished testing.**

**Run it.** The log should end with `Started LeaseLedgerApplication` and no `ERROR` lines. If startup fails, the error names the missing setting.

---

## 4. Import the collection into Postman

Postman → **Import** → choose `postman/LeaseLedger.postman_collection.json` from the project.

The collection has two variables (collection → **Variables** tab):

| Variable | Value |
|---|---|
| `baseUrl` | `http://localhost:8080` |
| `mailpitUrl` | `http://localhost:8025` |

Everything else, such as tokens, ids and email addresses, is filled in automatically as you go.

### How the collection works

- **Send the requests in order, top to bottom.** Each request saves what the next ones need: "Register manager" saves the manager's token, "Create lease" saves the lease and invoice ids, and so on. To see the saved values, open the collection's **Variables** tab.
- **Each response is checked automatically.** After sending, open the **Test Results** tab under the response. Green means the API behaved as expected, including the requests that are *supposed* to fail, such as "(expect 403)".
- **Every run uses new email addresses.** "Register manager" generates a fresh set, so you can run the collection again at any time without clearing the database.
- **Authorization is set per request.** Each request's **Authorization** tab shows which token it uses: manager, tenant, or none.
- **Console.** View → **Show Postman Console** shows extra details some requests log, such as the photo links.

You can also run a whole folder at once (right-click the folder → **Run folder**), but sending one at a time teaches more.

---

## 5. The walkthrough

### Folder 0: Health

`{"status":"UP"}`. If this fails, the app isn't running or isn't on port 8080.

### Folder 1: Accounts

Registration, login, your profile, and three refusals: no token (401), wrong password (401), same email again (409).

Copy the `accessToken` from "Register manager" into jwt.io and look at its payload: your user id and role are readable, but you can't change them without breaking the signature.

### Folder 2: Properties and units

One property with units 101 to 104. Then the security checks:

- **Tenant lists properties:** 403. They are logged in, but have the wrong role.
- **Other manager opens my property:** 404, not 403, so nobody can probe which ids exist.

### Folder 3: Lease and invoices

The lease creates five invoices: the deposit plus four quarterly payments of 25,500. Look at the response to see the due dates three months apart. Then a payment, paying twice (409), and a tenant trying to mark their own rent paid (403).

### Folder 4: Maintenance and photo upload

The photo takes three requests:

1. **Get an upload URL.** The response's `uploadUrl` starts with `https://leaseledger-bucket-1.s3.ap-south-1.amazonaws.com`. The test "URL is real AWS S3, not LocalStack" confirms it.
2. **Upload the file to S3.** Before sending, open the **Body** tab → **binary** → **Select File**, and choose a PNG image. This request goes straight to Amazon; the app is not involved. Expect `200` with an empty body.
3. **Attach the uploaded file.** The app asks S3 whether the file really exists and how big it is before saving anything.

Check from the AWS side:

- **S3 console** → `leaseledger-bucket-1` → `maintenance/` → a folder named after the request id → your file.
- After **"Manager views the request"**, the Postman Console prints two links. Open the first in a browser: the image appears. Open the second (the same address without the signature): `AccessDenied`. That proves the bucket is private.

Then the workflow: in progress, resolved with a note, reopening refused (409), a tenant resolving refused (403).

### Folder 5: Emails

Open http://localhost:8025: two emails to the tenant, "being worked on" and "resolved" with the manager's note. The request in this folder checks the same thing through Mailpit's API.

Each email went through your real SQS queue in Mumbai. In the **SQS console** → `leaseledger-notifications` → **Monitoring**, the "messages sent" and "messages deleted" graphs show them after a few minutes.

### Folder 6: Mail outage

This shows what happens when the mail server is down.

1. In **Docker Desktop**, stop **mailpit** (■).
2. Send **"Tenant reports another problem"** and **"Manager: in progress"**. Both succeed: the API doesn't wait for email.
3. Look at the **IntelliJ log**: `Notification not delivered; the queue will offer it again`.
4. In the **SQS console**, on the **Queues** list (not inside a queue), click the refresh button: `leaseledger-notifications` shows **Messages available 0, Messages in flight 1**. SQS is holding the message. Don't use "Poll for messages" on this queue: the console would take the message away from the app.
5. Within 4 minutes, start **mailpit** again in Docker Desktop and **wait 75 seconds**. (After 5 failed attempts, about 5 minutes, SQS moves the message to the dead-letter queue instead.)
6. Send **"the held email arrived"**: exactly 1 email. After the 60-second visibility timeout, SQS offered the message again and the worker delivered it.

The dead-letter queue stays empty: one failure is far below the limit of 5.

### Folder 7: Reminders and lease expiry

Three tenants, each set up to trigger a different email:

| Tenant | Lease | Email expected |
|---|---|---|
| soon | First payment due in 2 days | 1 "due on" reminder |
| late | Monthly, started 40 days ago | 2 "Overdue" reminders |
| ended | One year, ended 6 days ago | 1 "has ended" |

Send the three registrations and three leases, then **wait 75 seconds** before the next request, so both jobs have run. Then check the emails, the expired lease (status `ENDED`), and the property (1 vacant unit: 104 was freed).

The jobs keep running every minute, but each tenant still has the same number of emails. That is the dedup keys at work.

### Folder 8: Ending a lease early

Terminating the first lease cancels the 3 rent payments that aren't due yet. Payments already due stay owed.

If you get 4 instead of 3, you are testing between midnight and 01:30 India time: the app uses Dubai time, where it is still the previous day, so one more payment counts as "not yet due".

---

## 6. Look inside the database

Docker Desktop → Containers → **postgres** → **Exec** tab, then type:

```
psql -U leaseledger
```

Some queries to try (type `\q` to leave):

```sql
select id, status, start_date, end_date from leases order by id desc limit 5;
select type, sequence_no, due_date, amount, status from invoices where lease_id = (select max(id) from leases);
select dedup_key, attempts, published_at is not null as published from outbox_messages order by id desc limit 10;
```

The last one is the outbox: one row for every email the app decided to send, and whether the publisher has moved it to SQS yet.

---

## 7. When you've finished

- Remove the three **program arguments** from the IntelliJ run configuration, so the jobs go back to their normal schedule.
- Optionally delete the test photos: S3 console → `leaseledger-bucket-1` → `maintenance/` → select → Delete.
- Stop the containers in Docker Desktop if you like. PostgreSQL keeps its data.

## If something goes wrong

| What you see | Likely cause |
|---|---|
| Startup error naming `LEASELEDGER_JWT_SECRET` | The secret is missing, or shorter than 32 bytes |
| Startup error naming `LEASELEDGER_SQS_QUEUE_URL` | Notifications are enabled but the queue URL is empty |
| Upload URL contains `localhost:4566` | The `local` profile is active, or `LEASELEDGER_AWS_ENDPOINT` is set |
| `AccessDenied` in the IntelliJ log mentioning SQS | The account number or queue name in the IAM policy is wrong |
| `NonExistentQueue` in the log | The queue URL has a typo, or the queue is in another region |
| Photo upload returns `403 SignatureDoesNotMatch` | The `Content-Type` header isn't `image/png`, or the upload URL expired (they last 10 minutes; send step 1 again) |
| Photo upload returns `301` | `AWS_REGION` isn't the bucket's region |
| `401` on a request that should work, after a break | Tokens expire after 60 minutes. Send "Log in as manager" and "Log in as tenant" in folder 1 again; they save fresh tokens |
| `401` right after restarting the app | `LEASELEDGER_JWT_SECRET` changed, so old tokens no longer verify. Log in again as above |
| `401` on a fresh run | Requests were sent out of order, so a token variable is empty. Start again from "Register manager" |
| No emails at all | Mailpit is stopped, or `SPRING_MAIL_HOST` isn't set (emails then go to the IntelliJ log instead) |
| No reminder emails | The program arguments aren't set, so the jobs only run at 09:00 and 00:05 |
| Mailpit shows emails for addresses you don't recognise | The reminder job also emails tenants from older test data in the database. The checks search by this run's addresses, so they aren't affected |
