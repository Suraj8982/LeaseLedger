# Milestone 6: the React frontend (part 1)

A browser app for managers and tenants, talking to the same API that Postman did. Part 1 is the foundation: the project setup, logging in, keeping the session, sending each role to its own pages, and the manager's properties and units screens. Part 2 adds leases, invoices, payments and maintenance.

## What exists after part 1

| Page | Who | What it does |
|---|---|---|
| `/login`, `/register` | Anyone | Log in, or create a manager or tenant account |
| `/properties` | Manager | Properties with unit and vacancy counts; add a property |
| `/properties/:id` | Manager | A property's units; add or delete a unit; delete the property |
| `/my-leases` | Tenant | The tenant's leases |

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
└── tenant/               tenant pages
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

## Money and dates

- Amounts are formatted with `Intl.NumberFormat('en-AE', { currency: 'AED' })`: `AED 8,500.00`.
- Due dates come from the API as `2027-03-12`. They are turned into dates by their parts (year, month, day) rather than `new Date("2027-03-12")`, which JavaScript reads as midnight UTC and can display as the 11th in some time zones. Same lesson as the backend's clock: a calendar date is not a moment in time.

## How it was tested

- `npm run build` type-checks every file and builds the production bundle.
- `CorsTest` on the backend.
- **By hand in a browser**, with both servers running:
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

- **Leases, invoices, payments and maintenance** have no screens yet. That is part 2.
- **No refresh tokens.** After 60 minutes the user has to log in again.
- **No message on the login page after an expired session.** The user is redirected without being told why.
- **No pagination controls.** The properties page asks for up to 100.
- **Deleting a property uses the browser's own `confirm()` dialog.**
- **No automated UI tests.** Vitest and Testing Library would be the usual next step.
