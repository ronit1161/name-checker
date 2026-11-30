import { useRef, useState } from 'react';
import { useUsernameAvailability } from '../hooks/useUsernameAvailability.js';
import { registerUsername } from '../services/usernameService.js';
import { getUsernameValidationError } from '../utils/username.js';

const DEFAULT_DEBOUNCE_MS = 300;
const configuredDelay = Number(import.meta.env.VITE_DEBOUNCE_DELAY_MS);
const DEBOUNCE_DELAY_MS = Number.isFinite(configuredDelay) && configuredDelay >= 0
  ? configuredDelay
  : DEFAULT_DEBOUNCE_MS;

const STATUS_COPY = {
  idle: 'Enter a username to check availability.',
  waiting: 'Availability will be checked after you pause typing.',
  checking: 'Checking availability…',
  available: 'This username is available.',
  taken: 'This username is already taken.',
  invalid: 'Check the username format.',
  'network-error': 'Unable to reach the checker. Check that the backend is running.',
  'server-error': 'The check failed. Please try again.',
};

function StatusIcon({ status }) {
  if (status === 'checking') return <span className="spinner" aria-hidden="true" />;
  if (status === 'available') return <span className="status-icon status-icon--success" aria-hidden="true">✓</span>;
  if (status === 'taken' || status === 'invalid' || status.endsWith('error')) {
    return <span className="status-icon status-icon--warning" aria-hidden="true">!</span>;
  }
  return <span className="status-icon status-icon--idle" aria-hidden="true">@</span>;
}

function LookupStep({ title, description, result, state }) {
  return (
    <div className={`lookup-step lookup-step--${state}`}>
      <div className="lookup-step__copy">
        <h3>{title}</h3>
        <p>{description}</p>
        {result && <p className="lookup-step__result">{result}</p>}
      </div>
      <span className="lookup-step__marker" aria-label={state}>
        {state === 'answered' ? '✓' : state === 'waiting' ? '·' : '—'}
      </span>
    </div>
  );
}

function describeLookup(status) {
  const lookup = status.lookup;
  if (!lookup) {
    return {
      cache: { state: 'waiting', result: null },
      bloom: { state: 'waiting', result: null },
      database: { state: 'waiting', result: null },
    };
  }

  const cache = lookup.cacheStatus === 'HIT'
    ? { state: 'answered', result: 'Cache hit · answer returned' }
    : lookup.cacheStatus === 'UNAVAILABLE'
      ? { state: 'unavailable', result: 'Redis unavailable · continued without cache' }
      : { state: 'checked', result: 'Cache miss · continue lookup' };

  let bloom;
  switch (lookup.bloomStatus) {
    case 'NOT_CHECKED':
      bloom = { state: 'skipped', result: 'Skipped · cache answered' };
      break;
    case 'DEFINITELY_ABSENT':
      bloom = { state: 'answered', result: 'Definitely absent · available' };
      break;
    case 'POSSIBLY_PRESENT':
      bloom = { state: 'checked', result: 'Possible match · confirm in MySQL' };
      break;
    case 'UNAVAILABLE':
      bloom = { state: 'unavailable', result: 'Unavailable · continued to MySQL' };
      break;
    case 'NOT_READY':
      bloom = { state: 'unavailable', result: 'Not ready · continued to MySQL' };
      break;
    default:
      bloom = { state: 'waiting', result: 'No filter result' };
  }

  const database = lookup.databaseQueried
    ? { state: 'answered', result: 'Queried · authoritative answer' }
    : { state: 'skipped', result: 'Skipped · an earlier layer answered' };

  return { cache, bloom, database };
}

function formatMilliseconds(value, digits = 1) {
  return value === null || value === undefined || !Number.isFinite(value)
    ? '—'
    : `${value.toFixed(digits)} ms`;
}

export default function UsernameChecker() {
  const [username, setUsername] = useState('');
  const [registration, setRegistration] = useState({ status: 'idle', message: '' });
  const [availabilityRefresh, setAvailabilityRefresh] = useState(0);
  const registrationInFlight = useRef(false);
  const validationError = getUsernameValidationError(username);
  const status = useUsernameAvailability(username, validationError, DEBOUNCE_DELAY_MS, availabilityRefresh);
  const lookupPath = describeLookup(status);
  const isRegistering = registration.status === 'submitting';
  const canRegister = username.length > 0
    && !validationError
    && status.status !== 'taken'
    && !isRegistering
    && registration.status !== 'success'
    && registration.status !== 'conflict';
  const latestBackendLatency = status.lookup?.backendLatencyMs;

  async function handleRegistration(event) {
    event.preventDefault();
    if (!canRegister || registrationInFlight.current) return;

    registrationInFlight.current = true;
    const submittedUsername = username;
    setRegistration({ status: 'submitting', message: '' });
    try {
      const response = await registerUsername(submittedUsername);
      setRegistration({
        status: 'success',
        message: response.message || 'Username registered successfully',
      });
      setAvailabilityRefresh((current) => current + 1);
    } catch (error) {
      const isNetworkError = error instanceof TypeError;
      const isDuplicate = error.status === 409;
      setRegistration({
        status: isDuplicate ? 'conflict' : 'error',
        message: isNetworkError
          ? 'Unable to reach the registration service. Check that the backend is running.'
          : error.message || 'Registration failed. Please try again.',
      });
      if (isDuplicate) setAvailabilityRefresh((current) => current + 1);
    } finally {
      registrationInFlight.current = false;
    }
  }

  return (
    <main className="app-shell">
      <div className="ambient ambient--top" aria-hidden="true" />
      <div className="ambient ambient--bottom" aria-hidden="true" />
      <div className="dashboard">
        <header className="page-heading">
          <p className="eyebrow">Username Checker</p>
          <h1>Pick your username</h1>
          <p className="intro">
            Availability is checked while you type. The panel on the right shows which layer answered:
            cache, Bloom Filter, or the database.
          </p>
        </header>

        <div className="dashboard-grid">
          <section className="panel registration-panel" aria-labelledby="registration-heading">
            <h2 id="registration-heading">Create account</h2>
            <form onSubmit={handleRegistration} noValidate>
              <div className="input-group">
                <label htmlFor="username">Username</label>
                <div className={`input-wrap${status.status === 'invalid' ? ' input-wrap--invalid' : ''}`}>
                  <input
                    autoComplete="off"
                    autoCapitalize="none"
                    spellCheck="false"
                    id="username"
                    name="username"
                    type="text"
                    value={username}
                    disabled={isRegistering}
                    onChange={(event) => {
                      setUsername(event.target.value);
                      setRegistration({ status: 'idle', message: '' });
                    }}
                    placeholder="e.g. riverfox"
                    aria-invalid={status.status === 'invalid'}
                    aria-describedby="username-help username-error"
                  />
                  <span className="character-count" aria-hidden="true">{username.length}/16</span>
                </div>
                <div className="input-meta">
                  <p id="username-help">Use 4–16 characters: English letters and numbers.</p>
                  <p id="username-error" className="validation-message" aria-live="polite">
                    {status.status === 'invalid' ? status.message : ''}
                  </p>
                </div>
              </div>

              <div className={`availability-status availability-status--${status.status}`} role="status" aria-live="polite">
                <StatusIcon status={status.status} />
                <div>
                  <p className="availability-status__title">
                    {status.status === 'available' ? 'Available' : status.status === 'taken' ? 'Taken' : 'Availability'}
                  </p>
                  <p className="availability-status__detail">
                    {status.status === 'invalid' ? status.message : status.message || STATUS_COPY[status.status]}
                  </p>
                  {status.latencyMs !== null && status.latencyMs !== undefined && (
                    <p className="latency-line">
                      Browser round trip {formatMilliseconds(status.latencyMs, 0)}
                      {latestBackendLatency !== null && latestBackendLatency !== undefined
                        ? ` · backend ${formatMilliseconds(latestBackendLatency, 2)}`
                        : ''}
                    </p>
                  )}
                </div>
              </div>

              <button className="register-button" type="submit" disabled={!canRegister}>
                {isRegistering ? 'Registering…' : registration.status === 'success' ? 'Registered' : 'Register username'}
              </button>
              {registration.message && (
                <p
                  className={`registration-message registration-message--${registration.status}`}
                  role={registration.status === 'success' ? 'status' : 'alert'}
                  aria-live={registration.status === 'success' ? 'polite' : 'assertive'}
                >
                  {registration.message}
                </p>
              )}
            </form>
            <p className="registration-note">
              The availability check is advisory. Registration makes the authoritative uniqueness check in MySQL.
            </p>
          </section>

          <aside className="panel lookup-panel" aria-labelledby="lookup-heading">
            <div className="lookup-heading-row">
              <div>
                <p className="eyebrow">Live request trace</p>
                <h2 id="lookup-heading">Lookup path</h2>
              </div>
              {status.lookup?.source && <span className="answer-source">{status.lookup.source.replace('_', ' ')}</span>}
            </div>

            <div className="lookup-steps" aria-live="polite">
              <LookupStep
                title="Cache"
                description="Recent availability results · short TTL"
                result={lookupPath.cache.result}
                state={lookupPath.cache.state}
              />
              <LookupStep
                title="Bloom Filter"
                description="Definitely absent means free"
                result={lookupPath.bloom.result}
                state={lookupPath.bloom.state}
              />
              <LookupStep
                title="Database"
                description="MySQL · source of truth"
                result={lookupPath.database.result}
                state={lookupPath.database.state}
              />
            </div>

            <div className="metrics-grid" aria-label="Lookup metrics">
              <div className="metric-card">
                <span>Checks</span>
                <strong>{status.metrics.checks}</strong>
              </div>
              <div className="metric-card">
                <span>Avg latency</span>
                <strong>{formatMilliseconds(status.metrics.averageLatencyMs)}</strong>
              </div>
              <div className="metric-card">
                <span>Cache hits</span>
                <strong>{status.metrics.cacheHits}</strong>
              </div>
              <div className="metric-card">
                <span>DB reads avoided</span>
                <strong>{status.metrics.dbReadsAvoided}</strong>
              </div>
            </div>
            <p className="request-summary">
              Requests sent: {status.metrics.requestsSent}. Typing fast cancels older checks.
            </p>
            <p className="lookup-explanation">
              The lookup stops when a layer can answer. A Bloom Filter match is only a possibility, so MySQL confirms it.
            </p>
          </aside>
        </div>
      </div>
    </main>
  );
}
