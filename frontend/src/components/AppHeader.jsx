import { useState } from 'react';
import { MoonIcon } from '@phosphor-icons/react/dist/csr/Moon';
import { SunIcon } from '@phosphor-icons/react/dist/csr/Sun';
import { useAuth } from '../auth/AuthProvider.jsx';
import { useLocale } from '../i18n.jsx';
import LanguageSwitcher from './LanguageSwitcher.jsx';
import { utilityIcon } from './icons.jsx';

function initialTheme() {
  const explicit = document.documentElement.dataset.theme;
  if (explicit === 'light' || explicit === 'dark') return explicit;

  try {
    const stored = window.localStorage.getItem('theme');
    if (stored === 'light' || stored === 'dark') return stored;
  } catch {
    // Storage can be unavailable in private or restricted contexts.
  }

  return typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-color-scheme: dark)').matches
    ? 'dark'
    : 'light';
}

export default function AppHeader({ account, children }) {
  const { enabled, user, signOut } = useAuth();
  const { copy } = useLocale();
  const [theme, setTheme] = useState(initialTheme);
  const isDark = theme === 'dark';

  function toggleTheme() {
    const next = isDark ? 'light' : 'dark';
    document.documentElement.dataset.theme = next;
    try {
      window.localStorage.setItem('theme', next);
    } catch {
      // The theme still applies for this session.
    }
    setTheme(next);
  }

  return (
    <header className="app-header">
      <span className="wordmark" aria-label={copy.WORDMARK}>
        {copy.WORDMARK}
      </span>
      <div className="app-header__controls">
        <div className="user-bar">
          <span className="user-bar__account">{user?.email || account || copy.USER_BAR_EMAIL_PLACEHOLDER}</span>
          <LanguageSwitcher />
          <button
            type="button"
            className="theme-toggle"
            onClick={toggleTheme}
            aria-label={isDark ? copy.THEME_TO_LIGHT : copy.THEME_TO_DARK}
          >
            {isDark ? (
              <SunIcon
                size={20}
                weight="duotone"
                color="currentColor"
                aria-hidden="true"
                focusable="false"
              />
            ) : (
              <MoonIcon
                size={20}
                weight="duotone"
                color="currentColor"
                aria-hidden="true"
                focusable="false"
              />
            )}
            <span className="theme-toggle__label">
              {isDark ? copy.THEME_LIGHT : copy.THEME_DARK}
            </span>
          </button>
          {enabled && (
            <button type="button" onClick={signOut} aria-label={copy.SIGN_OUT}>
              {utilityIcon('log-out', 18, 'sign-out__icon')}
              <span className="sign-out__label">{copy.SIGN_OUT}</span>
            </button>
          )}
        </div>
        {children && <div className="app-header__status">{children}</div>}
      </div>
    </header>
  );
}
