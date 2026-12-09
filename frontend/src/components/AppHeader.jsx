import { WORDMARK, SIGN_OUT, USER_BAR_EMAIL_PLACEHOLDER } from '../copy.js';
import { useAuth } from '../auth/AuthProvider.jsx';

export default function AppHeader({ account, children }) {
  const { enabled, signOut, user } = useAuth();
  return (
    <header className="app-header">
      <span className="wordmark" aria-label={WORDMARK}>
        {WORDMARK}
      </span>
      <div className="user-bar">
        <span>{user?.email || account || USER_BAR_EMAIL_PLACEHOLDER}</span>
        {enabled && (
          <button type="button" onClick={signOut}>
            {SIGN_OUT}
          </button>
        )}
      </div>
      {children}
    </header>
  );
}
