import { Link } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

const REPO = 'https://github.com/Suraj8982/LeaseLedger';

/** What the sample schedule in the hero shows. Made up: nothing here comes from the API. */
const SAMPLE = [
  { label: 'Rent 1 of 4', due: '15 Jan', status: 'Paid' },
  { label: 'Rent 2 of 4', due: '15 Apr', status: 'Paid' },
  { label: 'Rent 3 of 4', due: '15 Jul', status: 'Overdue' },
  { label: 'Rent 4 of 4', due: '15 Oct', status: 'Pending' },
];

/**
 * The public front page. It needs nothing from the API, so it appears at once even when
 * the API's free server is asleep.
 */
export function WelcomePage() {
  const { user, loading } = useAuth();
  const loggedIn = user !== null || loading;

  return (
    <div className="welcome">
      <section className="hero">
        <div>
          <h1>Know which rent is paid, and which isn't.</h1>
          <p className="lead">
            In the UAE, a year's rent is often split into a few cheques. LeaseLedger works out the payment
            schedule, tracks what has been paid, and lets tenants pay by card.
          </p>
          <div className="actions">
            {loggedIn ? (
              <Link className="button" to="/home">Go to my account</Link>
            ) : (
              <>
                <Link className="button" to="/register">Create an account</Link>
                <Link className="button secondary" to="/login">Log in</Link>
              </>
            )}
          </div>
        </div>
        <figure className="sample">
          <figcaption>Example: AED 120,000 a year, in 4 payments</figcaption>
          <ul>
            {SAMPLE.map(s => (
              <li key={s.label}>
                <span>{s.label}<span className="muted small"> · due {s.due}</span></span>
                <span className={`status status-${s.status.toLowerCase()}`}>{s.status}</span>
              </li>
            ))}
          </ul>
        </figure>
      </section>

      <section className="columns">
        <div className="card">
          <h2>For property managers</h2>
          <ul>
            <li>List buildings and units, and see which are vacant</li>
            <li>Create a lease and get its full payment schedule</li>
            <li>See what's overdue and record cheques</li>
            <li>Follow maintenance requests until they're fixed</li>
          </ul>
        </div>
        <div className="card">
          <h2>For tenants</h2>
          <ul>
            <li>See every payment and when it's due</li>
            <li>Pay by card on Stripe's secure page</li>
            <li>Report a problem, with photos</li>
            <li>See when it's being worked on and resolved</li>
          </ul>
        </div>
      </section>

      <section>
        <h2>Try the demo</h2>
        <ol>
          <li>Create a <strong>tenant</strong> account in a private window, and a <strong>property manager</strong> account in this one.</li>
          <li>As the manager, add a property and a unit, then create a lease using the tenant's email.</li>
          <li>As the tenant, pay with test card <code>4242 4242 4242 4242</code>, any future date and any CVC.</li>
        </ol>
        <p className="muted small">
          This is a portfolio project, and no real money moves. Please use a made-up password and don't enter
          real card details.
        </p>
      </section>

      <section>
        <h2>How it's built</h2>
        <p>
          Java 17 and Spring Boot, PostgreSQL, and React with TypeScript. Photos are stored in Amazon S3,
          notifications go through Amazon SQS, and card payments use Stripe. GitHub Actions tests and deploys
          every change. <a href={REPO}>See the code on GitHub</a>.
        </p>
      </section>
    </div>
  );
}
