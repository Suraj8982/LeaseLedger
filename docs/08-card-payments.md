# Phase 2: card payments with Stripe

Tenants can now pay an invoice by card from the web app. This document explains it from the ground up, assuming no previous payment-gateway experience.

## 1. What a payment gateway is

A shop can't take money from a card by itself. Between the shop and the card's bank sits a chain of companies: the card network (Visa, Mastercard), the bank that issued the card, and the bank that receives the money for the shop. A **payment gateway** (also called a payment provider or processor) is the company that connects a website to that chain.

Stripe is one. Others common in the UAE are Checkout.com, Network International, Telr and PayTabs; in India, Razorpay. They all offer the same basic deal: "send your customer to us, we collect the money, and we tell you when it has arrived."

## 2. Test mode

Every Stripe account has two separate worlds:

| | Test mode | Live mode |
|---|---|---|
| Keys | `sk_test_...` | `sk_live_...` |
| Money | None. Nothing is ever charged | Real |
| Cards | Stripe's published test numbers, e.g. `4242 4242 4242 4242` | Real cards |
| Needs business verification | No | Yes |

LeaseLedger uses **test mode only**. It goes further: `StripePaymentGateway` refuses to start if given a key that doesn't begin with `sk_test_`, so this project can never take real money by mistake.

## 3. The most important rule: never handle card numbers yourself

Anyone who stores, processes or even *receives* card numbers must follow **PCI DSS**, a strict security standard with audits. The way small teams avoid most of that burden is to let the card number go **only** to the payment provider.

LeaseLedger uses **Stripe Checkout**: a payment page hosted by Stripe, on Stripe's own domain. The tenant types their card number there. It never passes through LeaseLedger's server or React app. That's why there's no card form anywhere in this code.

The alternative, embedding Stripe's card fields inside your own page (Stripe Elements), also keeps the number away from your server, but takes more code. Hosted checkout is the simplest safe option and a common choice in production.

## 4. The whole flow, step by step

```
 Tenant's browser            LeaseLedger API                    Stripe
       │ 1. clicks "Pay online"      │                              │
       │ ──────────────────────────► │ 2. create a Checkout Session │
       │                             │ ───────────────────────────► │
       │                             │ ◄── session id + page URL ── │
       │ ◄── checkoutUrl ─────────── │ 3. save Payment (PENDING)    │
       │                                                            │
       │ 4. browser goes to Stripe's page, tenant types card ─────► │
       │                                                            │ 5. charges the card
       │ ◄──────────── 6. redirect back to /payments/result ─────── │
       │                                                            │
       │                             │ ◄── 7. webhook: "session     │
       │                             │      completed, paid", SIGNED│
       │                             │ 8. verify signature, check   │
       │                             │    amount, mark invoice PAID,│
       │                             │    queue the receipt email   │
       │                             │ ─── 200 OK ────────────────► │
       │ 9. result page keeps asking │                              │
       │    the API: "is it paid?" ► │ ── "PAID" ──►                │
```

1. **The tenant clicks "Pay online"** on an unpaid invoice.
2. **The API asks Stripe for a Checkout Session:** "a payment page for AED 25,500.00, for this tenant's email; when done, send them back here." It includes the invoice id as a reference.
3. **The API records a `Payment` row** with status `PENDING`, and returns Stripe's page address.
4. **The browser goes to Stripe's page.** The tenant types their card details there.
5. **Stripe charges the card**, in test mode pretending to.
6. **Stripe sends the browser back** to `/payments/result?invoice=…&outcome=success`.
7. **Separately, Stripe's server calls LeaseLedger's server:** a **webhook** saying "checkout session `cs_…` completed and was paid".
8. **The API verifies the webhook and updates everything in one transaction:** invoice `PAID`, payment `SUCCEEDED`, receipt email queued in the outbox.
9. **The result page has been asking the API** "is invoice … paid?" every two seconds. Now it says yes.

## 5. Why the redirect (step 6) doesn't count as proof

The address the tenant comes back to is just a URL. Anyone can type `…/payments/result?invoice=7&outcome=success` without paying. It can also fail to happen at all: the tenant closes the tab after paying, or their connection drops.

So LeaseLedger **never marks anything paid because of the redirect.** The result page only *displays* the invoice's real status from the API. Only Stripe's own word can: normally the **webhook** (step 7), sent from Stripe's server to ours, or Stripe's answer when our server asks it directly (section 10).

That's also why the result page says "Confirming your payment…" and keeps checking: the browser often arrives a second or two before the webhook does.

## 6. Webhooks, and why they must be verified

A **webhook** is the provider calling *your* server when something happens, instead of you asking it repeatedly. The URL is public: `POST /api/payments/stripe/webhook`. That raises the obvious problem: **what stops anyone from sending "invoice 7 is paid" to that URL?**

The answer is a **signature**:

1. When you register the webhook in Stripe's dashboard, Stripe gives you a **signing secret** (`whsec_…`). Only Stripe and your server know it.
2. For every delivery, Stripe computes **HMAC-SHA256** of `timestamp + "." + exact body` using that secret, and sends it in the `Stripe-Signature` header.
3. `StripeWebhookVerifier` recomputes it with the same secret and compares. If anything differs, the request is rejected with 400 and nothing changes.

That check proves three things at once:

| Attack | Why it fails |
|---|---|
| Someone invents a webhook | They don't know the secret, so they can't produce a matching signature |
| Someone changes a real webhook, say the amount | The signature was computed over the original body and no longer matches |
| Someone captures a real webhook and replays it later | The signed timestamp is older than 5 minutes and is rejected |

The tests check all three. One detail: the controller reads the body as the **exact raw string**. The signature covers those exact bytes, so parsing the JSON first and turning it back into text could change spacing and break verification.

This is the same idea as the JWT signatures in milestone 1: a value only the server and the trusted party know, used to prove who wrote a message and that it wasn't changed.

## 7. The same event can arrive twice: idempotency

Webhook providers guarantee delivery **at least once**. If LeaseLedger is slow to answer (the free API is waking up, say), Stripe treats it as failed and **sends the same event again**, retrying with increasing gaps for up to a few days. So the handler must be **idempotent**: handling an event twice must have the same effect as handling it once.

Two layers make it so:

1. **Event ids.** Every Stripe event has a unique id (`evt_…`). The handler first inserts it into `processed_webhook_events`. If it's already there, the delivery is a repeat and is acknowledged without doing anything. If two copies arrive at the same moment, the database's primary key lets only one insert succeed; the other fails, Stripe retries it, and it's then recognised as a repeat.
2. **State checks.** Even without that table, an invoice that is already `PAID` is never marked paid again.

The same idea appears in milestone 5's notification worker, which records a dedup key before sending each email.

**Idempotency keys** are the same idea in the other direction. When the API asks Stripe to create a checkout, it sends a key like `invoice-7-attempt-1`. If the request times out and is retried with the same key, Stripe returns the session it already created instead of making a second one.

## 8. Never trust the amount: verify it

When the webhook says "paid", the handler checks that the amount charged and the currency are exactly what LeaseLedger asked for. If not, the payment is marked `FAILED` with the reason, and the invoice stays unpaid. A misconfiguration or a bug shouldn't be able to settle a AED 25,500 invoice with AED 1.

## 9. Money in the smallest unit

Payment APIs take amounts as **whole numbers of the smallest unit**, here **fils** (100 fils = 1 dirham), so there are no decimal rounding problems:

```
AED 25,500.00  →  2550000
```

`PaymentService.toMinorUnits` does this conversion exactly and throws rather than round if an amount ever had a fraction of a fil. This is the same "never use floating point for money" rule as `BigDecimal` in milestone 3.

## 10. Things that can go wrong, and what the code does

| Situation | What happens |
|---|---|
| The tenant clicks "Pay online" twice, or comes back later | The same open checkout is reused, not a second one, so there's never two payable pages for one invoice |
| The tenant paid, but the webhook never arrived | The invoice still looks unpaid. On the next "Pay online", the API asks Stripe what became of the earlier checkout, finds it paid, and marks the invoice paid instead of charging again. This really happened: `checkout.session.completed` wasn't selected in Stripe, and the app kept sending the tenant back to a finished payment page |
| The tenant closes Stripe's page without paying | Nothing charged. After an hour Stripe expires the session and sends `checkout.session.expired`; the payment becomes `EXPIRED` and a new one can be started |
| The tenant pays, but meanwhile the manager recorded a cheque | Money was taken for an already-paid invoice. The payment is marked `REFUND_REQUIRED` and logged, rather than silently lost |
| A webhook arrives for a checkout this app didn't create | Logged and ignored (200, so Stripe stops retrying) |
| Stripe is down when the tenant clicks "Pay" | The API answers 502 "The payment provider is unavailable" |
| The API is asleep when the webhook comes | Stripe retries until the API answers; the payment is applied a little later |
| No Stripe key configured | No "Pay online" button; the endpoint returns 503. Manual "Record payment" still works |

## 11. What's in the code

| File | Job |
|---|---|
| `V6__create_payments.sql` | `payments` (one row per attempt) and `processed_webhook_events` |
| `PaymentGateway` | What the app needs from any provider. Stripe is one implementation, so swapping to Checkout.com means adding a class, not rewriting the service |
| `StripePaymentGateway` | Creates Checkout Sessions with Stripe's SDK; refuses live keys |
| `StripeWebhookVerifier` | Checks the `Stripe-Signature` header |
| `PaymentService` | Starting a checkout; handling webhooks idempotently; the amount check; the receipt |
| `PaymentController` | `GET /api/payments/config`, `POST /api/invoices/{id}/checkout`, `POST /api/payments/stripe/webhook` |
| Web app: `payments/api.ts`, `PaymentResultPage.tsx`, the "Pay online" button in `InvoiceRow` | |

## 12. How it's tested

`PaymentFlowTest` uses a fake gateway for *creating* checkouts (no network), but webhooks go through the **real** signature verification: the test signs each body with HMAC-SHA256 exactly as Stripe does. It covers:

- a full payment, through to the receipt email
- the same event delivered twice
- a missing signature, the wrong secret, a tampered body and an old replayed delivery
- a wrong amount
- paying an invoice that was already paid by cheque
- reusing an open checkout, and replacing an expired one
- who may pay (only the invoice's tenant) and when (only while pending)
- events this app doesn't recognise

`StripePaymentGatewayTest` checks that live keys are refused and that fils conversion is exact.

## 13. Known limitations

- **Refunds are flagged, not made.** `REFUND_REQUIRED` payments would need a manager screen and a call to Stripe's refunds API.
- **Cards only.** Payment methods that settle later (some bank transfers) would also need the `checkout.session.async_payment_succeeded` and `…_failed` events.
- **No scheduled reconciliation.** A missed webhook is noticed only when the tenant clicks "Pay online" again. A real system would also check unresolved payments with Stripe on a schedule.
- **Test mode only,** by design.

## Glossary

| Term | Meaning |
|---|---|
| Payment gateway / provider | The company that connects your site to the card networks and banks |
| Checkout Session | Stripe's object for one hosted payment page |
| Payment Intent (`pi_…`) | Stripe's record of the money movement itself; its id is the payment reference |
| Webhook | The provider calling your server when something happens |
| Signing secret | Shared secret used to sign webhooks (`whsec_…`) |
| HMAC | A signature made with a shared secret; proves who sent a message and that it wasn't changed |
| Idempotent | Doing it twice has the same effect as doing it once |
| Idempotency key | A value sent with a request so a retry doesn't repeat the action |
| PCI DSS | The card industry's security standard for anyone handling card data |
| Minor units | The smallest unit of a currency: fils, cents, paise |
