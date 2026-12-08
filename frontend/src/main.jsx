import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.jsx';
import { AuthProvider } from './auth/AuthProvider.jsx';
import { SignInGate } from './auth/SignInGate.jsx';
import { loadConfig } from './config.js';
import './styles.css';

const root = createRoot(document.getElementById('root'));
const { config, error } = loadConfig(window);

if (error) {
  root.render(
    <main className="config-error" role="alert">
      <h1>Notifications</h1>
      <p>{error}</p>
      <p>Check the runtime configuration for this deployment.</p>
    </main>,
  );
} else {
  root.render(
    <React.StrictMode>
      <AuthProvider config={config}>
        <SignInGate>
          <App config={config} />
        </SignInGate>
      </AuthProvider>
    </React.StrictMode>,
  );
}
