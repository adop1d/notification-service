import React from 'react';
import { createRoot } from 'react-dom/client';
import { loadConfig } from './config.js';
import ConfigErrorScreen from './components/ConfigErrorScreen.jsx';
import { LocaleProvider } from './i18n.jsx';
import './styles.css';

const root = createRoot(document.getElementById('root'));
const { config, error } = loadConfig(window);

if (error) {
  root.render(
    <LocaleProvider>
      <ConfigErrorScreen error={error} />
    </LocaleProvider>,
  );
} else {
  // Auth and the dashboard are only loaded once the runtime config is valid.
  Promise.all([
    import('./auth/AuthProvider.jsx'),
    import('./auth/SignInGate.jsx'),
    import('./App.jsx'),
  ]).then(([{ AuthProvider }, { SignInGate }, { default: App }]) => {
    root.render(
      <React.StrictMode>
        <LocaleProvider>
          <AuthProvider config={config}>
            <SignInGate>
              <App config={config} />
            </SignInGate>
          </AuthProvider>
        </LocaleProvider>
      </React.StrictMode>,
    );
  });
}
