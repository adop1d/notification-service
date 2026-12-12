import { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { CATALOGUES, DEFAULT_LOCALE } from './copy.js';

const STORAGE_KEY = 'locale';
const LocaleContext = createContext({
  locale: DEFAULT_LOCALE,
  setLocale: () => {},
  copy: CATALOGUES[DEFAULT_LOCALE],
});

function initialLocale() {
  try {
    const stored = window.localStorage.getItem(STORAGE_KEY);
    if (stored === 'es' || stored === 'en') return stored;
  } catch {
    // Storage can be unavailable in private or restricted contexts.
  }
  return DEFAULT_LOCALE;
}

export function LocaleProvider({ children }) {
  const [locale, setLocaleState] = useState(initialLocale);
  const copy = CATALOGUES[locale];

  useEffect(() => {
    document.documentElement.lang = locale;
    document.title = `${copy.APP_NAME} — ${copy.PAGE_TITLE}`;
  }, [locale, copy]);

  const value = useMemo(
    () => ({
      locale,
      copy,
      setLocale(next) {
        if (next !== 'es' && next !== 'en') return;
        try {
          window.localStorage.setItem(STORAGE_KEY, next);
        } catch {
          // The language still applies for this session.
        }
        setLocaleState(next);
      },
    }),
    [locale, copy],
  );

  return (
    <LocaleContext.Provider value={value}>{children}</LocaleContext.Provider>
  );
}

export function useLocale() {
  return useContext(LocaleContext);
}
