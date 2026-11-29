import { USERNAME_MAX_LENGTH } from '../utils/username.js';

export default function UsernameInput({ value, onChange, status, error }) {
  const hasError = status === 'invalid';

  return (
    <div>
      <label htmlFor="username" className="mb-2 block text-sm font-medium text-slate-700">
        Username
      </label>
      <div className={`input-shell ${hasError ? 'input-shell-error' : ''}`}>
        <span className="select-none text-lg text-slate-400" aria-hidden="true">@</span>
        <input
          id="username"
          name="username"
          type="text"
          autoComplete="off"
          autoCapitalize="none"
          spellCheck="false"
          maxLength={USERNAME_MAX_LENGTH}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          placeholder="your_handle"
          aria-invalid={hasError}
          aria-describedby={hasError ? 'username-error' : 'username-hint'}
          className="min-w-0 flex-1 bg-transparent py-3.5 text-base text-slate-900 outline-none placeholder:text-slate-400"
        />
        <span className="text-xs tabular-nums text-slate-400">{value.length}/{USERNAME_MAX_LENGTH}</span>
      </div>
      <p id={hasError ? 'username-error' : 'username-hint'} className={`mt-2 min-h-5 text-xs ${hasError ? 'text-rose-600' : 'text-slate-500'}`}>
        {hasError ? error : 'Letters, numbers, and underscores. Case is preserved.'}
      </p>
    </div>
  );
}
