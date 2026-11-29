const styles = {
  idle: 'status-neutral',
  checking: 'status-neutral',
  invalid: 'status-invalid',
  available: 'status-available',
  taken: 'status-taken',
  error: 'status-error',
};

const labels = {
  idle: ['Ready when you are', 'Type a username and we’ll check it as you go.'],
  checking: ['Checking availability', 'Looking for an exact match…'],
  invalid: ['Check the format', 'Only letters, numbers, and underscores are accepted.'],
  available: ['That handle is available', 'Looks like you can claim this one.'],
  taken: ['This handle is taken', 'Try a small variation to make it yours.'],
  error: ['Couldn’t complete the check', 'Check your connection and try again.'],
};

export default function StatusMessage({ status, data }) {
  const [title, description] = labels[status] || labels.idle;

  return (
    <section className={`status-card ${styles[status] || styles.idle}`} aria-live="polite" aria-atomic="true">
      <div className="flex items-start gap-3.5">
        <div className="status-icon" aria-hidden="true">
          {status === 'checking' ? <span className="spinner" /> : status === 'available' ? '✓' : status === 'taken' || status === 'invalid' || status === 'error' ? '!' : '⌕'}
        </div>
        <div className="min-w-0 flex-1">
          <h2 className="text-sm font-semibold tracking-tight">{title}</h2>
          <p className="mt-1 text-sm leading-5 opacity-75">{description}</p>
        </div>
        {data && <span className="shrink-0 pt-0.5 text-xs tabular-nums opacity-60">{data.responseTimeMs.toFixed(2)} ms</span>}
      </div>
    </section>
  );
}
