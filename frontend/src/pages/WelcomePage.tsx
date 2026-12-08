import { Link } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { Skyline } from '../components/Skyline';
import { Tilt } from '../components/Tilt';

const REPO = 'https://github.com/Suraj8982/LeaseLedger';
const TECH = ['Java 17', 'Spring Boot', 'PostgreSQL', 'React', 'TypeScript', 'Amazon S3', 'Amazon SQS', 'Stripe', 'Docker', 'GitHub Actions'];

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
        <Tilt className="hero-inner">
          <div className="hero-text">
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
          <div className="scene">
            <Skyline />
            <ul className="legend" aria-label="What the window colours mean">
              <li><i className="paid" />Paid</li>
              <li><i className="due" />Not due yet</li>
              <li><i className="overdue" />Overdue</li>
            </ul>
          </div>
        </Tilt>
      </section>

      <section className="tiles two">
        <Tilt className="tile">
          <h2>For property managers</h2>
          <ul>
            <li>List buildings and units, and see which are vacant</li>
            <li>Create a lease and get its full payment schedule</li>
            <li>See what's overdue and record cheques</li>
            <li>Follow maintenance requests until they're fixed</li>
          </ul>
        </Tilt>
        <Tilt className="tile">
          <h2>For tenants</h2>
          <ul>
            <li>See every payment and when it's due</li>
            <li>Pay by card on Stripe's secure page</li>
            <li>Report a problem, with photos</li>
            <li>See when it's being worked on and resolved</li>
          </ul>
        </Tilt>
      </section>

      <section>
        <h2 className="section-title">Try the demo</h2>
        <div className="tiles three">
          <Tilt className="tile step">
            <span className="num3d" aria-hidden="true">1</span>
            <h3>Create two accounts</h3>
            <p>A <strong>property manager</strong> here, and a <strong>tenant</strong> in a private window.</p>
          </Tilt>
          <Tilt className="tile step">
            <span className="num3d" aria-hidden="true">2</span>
            <h3>Create a lease</h3>
            <p>As the manager, add a property and a unit, then a lease with the tenant's email.</p>
          </Tilt>
          <Tilt className="tile step">
            <span className="num3d" aria-hidden="true">3</span>
            <h3>Pay the rent</h3>
            <p>As the tenant, use test card <code>4242 4242 4242 4242</code>, any future date and any CVC.</p>
          </Tilt>
        </div>
        <p className="muted small">
          This is a portfolio project, and no real money moves. Please use a made-up password and don't enter
          real card details.
        </p>
      </section>

      <section>
        <h2 className="section-title">How it's built</h2>
        <ul className="keys">
          {TECH.map(t => <li key={t}>{t}</li>)}
        </ul>
        <p>Every change is tested and deployed automatically. <a href={REPO}>See the code on GitHub</a>.</p>
      </section>
    </div>
  );
}
