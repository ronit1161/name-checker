import { useState } from 'react';
import StatusMessage from '../components/StatusMessage.jsx';
import UsernameInput from '../components/UsernameInput.jsx';
import useUsernameCheck from '../hooks/useUsernameCheck.js';

export default function UsernameChecker() {
  const [username, setUsername] = useState('');
  const result = useUsernameCheck(username);

  return (
    <main className="page-shell">
      <header className="topbar">
        <a className="brand" href="#home" aria-label="Handle home">
          <span className="brand-mark">h</span>
          <span>handle<span className="brand-period">.</span></span>
        </a>
        <span className="topbar-note"><span className="live-dot" /> Username checker</span>
      </header>

      <div className="checker-wrap">
        <div className="eyebrow"><span className="eyebrow-line" /> QUICK HANDLE CHECK</div>
        <h1>Find your<br /><span className="heading-accent">little corner.</span></h1>
        <p className="intro">A good username feels like yours. Check if the one you have in mind is still up for grabs.</p>

        <div className="checker-card">
          <UsernameInput value={username} onChange={setUsername} status={result.status} error={result.error} />
          <StatusMessage status={result.status} data={result.data} />
          <div className="card-footnote">
            <span className="lock-icon" aria-hidden="true">◈</span>
            Exact matches only <span className="footnote-dot">·</span> Your search isn’t saved
          </div>
        </div>

        <div className="examples" aria-label="Case sensitivity examples">
          <span className="examples-label">CASE MATTERS</span>
          <span className="example-pill">Mira</span>
          <span className="example-separator">≠</span>
          <span className="example-pill">mira</span>
          <span className="example-separator">≠</span>
          <span className="example-pill">MIRA</span>
        </div>
      </div>

      <footer className="footer">
        <span>Just checking. No account needed.</span>
        <span>Built for exact matches <span className="footer-star">✳</span></span>
      </footer>
    </main>
  );
}
