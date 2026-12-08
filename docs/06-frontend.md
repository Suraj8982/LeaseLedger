# Milestone 6: the React frontend

A browser app for managers and tenants, talking to the same API that Postman did. Part 1 built the foundation: the project setup, logging in, keeping the session, sending each role to its own pages, and the manager's properties and units screens. Part 2 added leases, payments and maintenance, including photo upload from the browser.

## The pages

| Page | Who | What it does |
|---|---|---|
| `/login`, `/register` | Anyone | Log in, or create a manager or tenant account |
| `/properties` | Manager | Properties with unit and vacancy counts; add a property |
| `/properties/:id` | Manager | A property's units; add or delete a unit; delete the property |
| `/leases` | Manager | All leases, with tenant, term, rent and status |
| `/leases/new` | Manager | Create a lease: pick a vacant unit, the tenant's email, start date, term, number of payments and deposit |
| `/leases/:id` | Both | The payment schedule with paid, outstanding and overdue totals. Manager: record a payment, end the lease early. Tenant: report a problem |
| `/payments` | Both | Invoices filtered by overdue, to pay, paid, cancelled or all, a page at a time. Manager can record payments here too |
| `/maintenance` | Both | Requests filtered by status. Tenant: report a new one |
| `/maintenance/new` | Tenant | Describe the problem and its urgency |
| `/maintenance/:id` | Both | The request and its photos. Manager: start work, resolve with a note. Tenant: add photos, cancel while open |
| `/my-leases` | Tenant | The tenant's leases, each linking to its payment schedule |

## Stack

| Choice | Why |
|---|---|
| **React 19 + TypeScript** | TypeScript catches a renamed field or a wrong type at build time instead of in the browser |
| **Vite** | Starts in about a second and rebuilds instantly on save; `npm run build` produces static files for S3 |
| **React Router** | Pages with their own URLs, so back, refresh and bookmarks work |
| **TanStack Query** | Fetching, caching and refreshing server data, without hand-written loading and error state |
| **Plain CSS** | Small enough not to need a framework; colour variables give a dark mode for free |

The app is a **single-page application**: the browser downloads it once, and every later "page" is drawn by JavaScript using data fetched from the API. That is why it can be hosted as static files on S3 and CloudFront in milestone 7, with no server of its own.

## How the code is organised

```
frontend/src
├── api/client.ts         the one function that calls the API
├── api/types.ts          the JSON shapes, matching the backend's records
├── auth/session.ts       where the token is stored
├── auth/AuthContext.tsx  who is logged in, login/register/logout
├── auth/RequireAuth.tsx  sends logged-out users to /login, wrong roles home
├── components/           Layout (top bar), Field (labelled input with its error)
├── pages/                Login and Register
├── properties/           manager pages, and their API hooks in api.ts
├── leases/               leases, invoices and payments, shared by both roles
├── maintenance/          maintenance requests and photo upload
└── tenant/               the tenant's lease list
```

Grouped by feature, like the backend's packages.

## One place that talks to the API

`api/client.ts` is the only code that calls `fetch`. It:

1. Prefixes the API's address (`VITE_API_URL`, default `http://localhost:8080`).
2. Adds `Authorization: Bearer <token>` when logged in.
3. Sends and parses JSON.
4. Turns an error response into an `ApiError` with the server's message and its field errors. Forms show those messages next to the right inputs, so validation rules live only on the server and the UI never duplicates them.
5. Handles a 401 on a request that had a token: the token is dropped and the user is sent to the login page.

Point 5 is the fix for what you hit in Postman: an expired token used to mean every request failing. Now it means one trip to the login page.

## CORS: the one backend change

The app runs on `http://localhost:5173` and the API on `http://localhost:8080`. Different port, so a different **origin**, and browsers block JavaScript from reading responses from another origin unless that server allows it.

Before a request with an `Authorization` header or a JSON body, the browser sends a **preflight**: an `OPTIONS` request asking "may a page from localhost:5173 send a POST with these headers?". The API answers with `Access-Control-Allow-Origin` and related headers, and only then does the browser send the real request.

`SecurityConfig.corsConfigurationSource` defines the answer: allowed origins (from `LEASELEDGER_CORS_ORIGINS`, defaulting to the dev server), methods and headers. `.cors(...)` is registered before authentication, because a preflight never carries a token. `CorsTest` checks that the app's origin is allowed, another site is refused, and real responses carry the header.

**CORS protects users, not the API.** It stops a malicious website from using a visitor's browser to call the API. It does nothing against curl or Postman, which ignore it. The token is still what protects the data.

## Where the token lives

The token is in `localStorage`, so a refresh or a new tab stays logged in.

On load, the app asks the API who the token belongs to. If the API's free server is asleep, that answer can take a minute or two, and every visitor with a saved login used to see only "Loading…". Now the front page (`WelcomePage`) needs nothing from the API, so it appears at once; `ServerNotice` wakes the server and explains the wait; and no answer is treated differently from a 401, so a sleeping server no longer looks like being logged out.

`localStorage` is shared between tabs, but React's state isn't: each tab keeps its own copy of who is logged in. Logging out in one tab used to leave the others showing the old user's page until a refresh. `session.ts` now listens for the browser's `storage` event, which fires in every *other* tab when the token changes, so they log out (or switch user) straight away and drop the data they had cached.

The trade-off, worth knowing for interviews: any JavaScript on the page can read `localStorage`. If the app ever had a cross-site scripting (XSS) bug, an attacker's script could steal the token. React escapes everything it renders, which removes the most common XSS route, but the risk isn't zero.

The alternative is an **httpOnly cookie**, which JavaScript cannot read at all. But the browser then sends the cookie automatically with every request, which brings back CSRF, the attack the API currently avoids by not using cookies. Each option trades one risk for another. Many teams pick cookies plus CSRF tokens; for a portfolio project, `localStorage` with short-lived tokens is a reasonable, explainable choice.

## Who is logged in

`AuthContext` holds the session for the whole app. On load, if there is a token, it asks the API `GET /api/users/me`. It doesn't decode the token itself: the server is the only one that can say whether a token is still valid. While that request is in flight, protected pages show "Loading…" instead of flashing the login page.

On login or register, the React Query cache is cleared first, so nothing fetched for a previous user can appear for the next one on a shared computer.

## Hiding pages is not security

`RequireAuth` sends a tenant who opens `/properties` back to their own page, and the top bar shows only the links for the user's role. That is for the user's convenience only. Anyone can change the JavaScript in their own browser and see the page. But every request that page made would still go to the API, which checks the token and the role and returns 403. **The server is the real gate; the UI just avoids showing doors that won't open.**

## Server data with TanStack Query

Each piece of server data has a key, like `['properties']` or `['properties', 7, 'units']`. React Query fetches it once, caches it, and gives each component `data`, `isPending` and `error`.

After a change (adding a unit, say), the code **invalidates** `['properties']`. Every cached query whose key starts with that is refetched, so the unit list and the vacancy counts on the properties page both update without a manual reload.

Client errors (400 to 499) are not retried, because asking again won't change a 403 or 404. A network failure is retried once.

## One page, two roles

Lease detail, payments and maintenance are single pages used by both roles, like the API endpoints behind them. The page asks the same endpoint; the server decides what comes back (a manager's leases or a tenant's own) and what is allowed. The page only decides which **buttons** to show: "Record payment" and "End lease early" for the manager, "Report a problem" for the tenant. If a tenant forced the button to appear, the API would still answer 403.

## Uploading a photo from the browser

`useUploadPhoto` in `maintenance/api.ts` runs the same three steps as in docs/04, now from the browser:

1. `POST .../photos/upload-url` to the API, with the file's type. The answer is a signed S3 URL.
2. `PUT` the file straight to that URL with plain `fetch`. **No `Authorization` header:** the signature in the URL is the permission, and the API's token would mean nothing to S3.
3. `POST .../photos` with the object key, so the API checks the file in S3 and records it.

Step 2 is a cross-origin request from the app to the bucket, so the **bucket** needs a CORS rule allowing the app's origin and `PUT`, just as the API needed one. That is the rule set up in the S3 console earlier (and by `localstack/create-bucket.sh` locally). The browser sends its preflight to S3, not to the API.

The page checks the file's type and size (JPEG, PNG or WebP, up to 5 MB) before uploading, so the user gets an instant answer. The server still checks both itself: the browser's check is for speed, the server's is for safety.

Photos are shown with their signed `viewUrl`. Those links expire after 10 minutes; reopening the page fetches fresh ones.

## Keeping screens in step after a change

Some actions change data shown on several screens. Recording a payment changes the lease's totals, the payments list and its filters; creating or ending a lease changes unit vacancy on the properties pages. So those actions invalidate every related cache (`leases`, `invoices`, `properties`), and whichever screens are open refetch. The alternative, updating each cached list by hand, is faster but easy to get wrong; refetching is simple and correct.

## A bug React's Strict Mode caught

After an expired session, the login page should say why. The first version read a "session expired" flag and cleared it in the same step, inside an effect. In development, React's Strict Mode deliberately runs every effect twice, to expose effects that aren't safe to repeat. Mine wasn't: the first run cleared the flag and showed the message, and the second found nothing and hid it again. It was caught while testing in the browser.

The fix: reading the flag no longer clears it. Logging in again clears it, which happens exactly once. The general rule: an effect should be safe to run twice. If it changes something, it should be setting state to a value, not consuming something that can only be consumed once.

## Money and dates

- Amounts are formatted with `Intl.NumberFormat('en-AE', { currency: 'AED' })`: `AED 8,500.00`.
- Due dates come from the API as `2027-03-12`. They are turned into dates by their parts (year, month, day) rather than `new Date("2027-03-12")`, which JavaScript reads as midnight UTC and can display as the 11th in some time zones. Same lesson as the backend's clock: a calendar date is not a moment in time.

## How it was tested

- `npm run build` type-checks every file and builds the production bundle.
- `CorsTest` on the backend.
- **By hand in a browser (part 2)**, with the API, the app and LocalStack running:
  - **Manager:** created a lease through the form (monthly, started 40 days earlier, with a deposit); the schedule showed the deposit and two payments overdue (AED 22,000). Recorded the deposit with a cheque reference; totals updated to paid 5,000 and overdue 17,000. The payments page's overdue filter listed exactly the two late payments.
  - **Tenant:** saw the same schedule without payment buttons; reported a problem; added a photo, which went from the browser straight to S3 (preflight and PUT both succeeded) and appeared on the page.
  - **Manager:** moved the request to in progress, resolved it with a note, and saw the tenant's photo. Ended the lease early: future payments were cancelled, the two overdue ones stayed owed, and the unit became vacant again.
  - **Expired session:** after a corrupted token, the login page explained why (once the Strict Mode bug above was fixed); logging in again cleared the message.
  - **Mobile:** the lease page at phone width, with the table scrolling sideways.
  - The browser tools can't pick a file in a file dialog, so the test photo was handed to the page's file input from the browser console; the upload itself was the app's own code.
- **By hand in a browser (part 1)**, with both servers running:
  - **Logged out:** redirected to login.
  - **Manager:** registered; added a property, which appeared in the list without a reload; added a unit with rent 0, and the API's message appeared under the rent field; added a valid unit, shown as `AED 8,500.00`; a duplicate unit number was refused with the API's message.
  - **Corrupted token:** the stored token was overwritten and the page reloaded, sending the user back to login with the token removed.
  - **Tenant:** registered; landed on My leases; opening `/properties` sent them back; a lease created for them then appeared.
  - **Mobile:** the layout checked at phone width.
  - **Console:** no JavaScript errors.

There are no automated frontend tests yet.

## Running it

Start the API as usual (for example in IntelliJ with the `local` profile), then:

```bash
cd frontend
npm install
npm run dev
```

and open http://localhost:5173. To point the app at another API address, copy `frontend/.env.example` to `frontend/.env.local` and change `VITE_API_URL`. Anything in that file is visible to every user of the app, so it must never hold a secret.

## Known limitations

- **No refresh tokens.** After 60 minutes the user has to log in again.
- **Lists other than payments aren't paginated.** Properties and leases ask for up to 100, maintenance for 50.
- **Ending a lease and cancelling a request use the browser's `confirm()` dialog.**
- **Photos can't be deleted**, matching the API.
- **Wide tables scroll sideways on phones** rather than reflowing into cards.
- **No automated UI tests.** Vitest and Testing Library would be the usual next step.
