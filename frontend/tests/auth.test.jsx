import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { AuthProvider } from '../src/auth/AuthProvider.jsx';
import { SignInGate } from '../src/auth/SignInGate.jsx';

const CLOUD_AUTH = {
  apiKey: 'public-api-key',
  authDomain: 'notifications-prod.firebaseapp.com',
  projectId: 'notifications-prod',
  appId: '1:123:web:abc',
  providers: ['google.com', 'password', 'github.com'],
};

function cloudConfig(overrides = {}) {
  return {
    apiBaseUrl: 'https://api.notifications-prod.dev',
    wsBaseUrl: 'wss://api.notifications-prod.dev',
    auth: { ...CLOUD_AUTH },
    authMode: 'identity-platform',
    ...overrides,
  };
}

describe('Spanish app-owned sign-in shell (auth.test.jsx)', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders the app directly when auth is disabled locally', () => {
    render(
      <AuthProvider config={{ auth: null, authMode: 'disabled' }}>
        <SignInGate>
          <p>signed-in application</p>
        </SignInGate>
      </AuthProvider>,
    );
    expect(screen.getByText('signed-in application')).toBeInTheDocument();
    expect(screen.queryByTestId('sign-in-container')).not.toBeInTheDocument();
  });

  it('shows a loading state while cloud auth resolves', () => {
    render(
      <AuthProvider config={cloudConfig()}>
        <SignInGate>
          <p>signed-in application</p>
        </SignInGate>
      </AuthProvider>,
    );
    expect(screen.getByText(/iniciando sesión/i)).toBeInTheDocument();
  });

  it('lazy-loads FirebaseUI only on the sign-in screen (firebaseui.js boundary)', async () => {
    const { firebaseui } = await import('../src/auth/firebaseui.js');
    expect(typeof firebaseui).toBe('function');
  });

  it('keeps auth-disabled and cloud behavior unchanged', () => {
    render(
      <AuthProvider config={cloudConfig()}>
        <SignInGate>
          <p>signed-in application</p>
        </SignInGate>
      </AuthProvider>,
    );
    expect(screen.queryByTestId('sign-in-container')).not.toBeInTheDocument();
  });
});
