import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { AuthProvider } from '../src/auth/AuthProvider.jsx';
import { SignInGate } from '../src/auth/SignInGate.jsx';
import { isAuthEnabled, signInOptions } from '../src/auth/options.js';

const CLOUD_AUTH = {
  apiKey: 'public-api-key',
  authDomain: 'notifications-prod.firebaseapp.com',
  projectId: 'notifications-prod',
  appId: '1:123:web:abc',
  providers: ['google.com', 'password', 'github.com'],
};

describe('FirebaseUI provider configuration', () => {
  it('always offers Google and email/password', () => {
    expect(signInOptions(['google.com', 'password'])).toEqual(['google.com', 'password']);
  });

  it('adds GitHub only when it is configured', () => {
    expect(signInOptions(CLOUD_AUTH.providers)).toEqual([
      'google.com',
      'password',
      'github.com',
    ]);
    expect(signInOptions(['google.com', 'password'])).not.toContain('github.com');
  });

  it('never exposes an anonymous path in cloud mode', () => {
    expect(() => signInOptions(['google.com', 'password', 'anonymous'])).toThrow(/anonymous/i);
    expect(signInOptions(CLOUD_AUTH.providers)).not.toContain('anonymous');
  });

  it('treats auth as enabled only when Identity Platform settings are present', () => {
    expect(isAuthEnabled(null)).toBe(false);
    expect(isAuthEnabled(CLOUD_AUTH)).toBe(true);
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
});
