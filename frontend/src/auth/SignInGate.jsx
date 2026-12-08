import { useEffect, useRef } from 'react';
import { auth as firebaseuiAuth } from 'firebaseui';
import 'firebaseui/dist/firebaseui.css';
import { useAuth } from './AuthProvider.jsx';
import { signInOptions } from './options.js';
import './firebaseui-theme.css';

export function SignInGate({ children }) {
  const { enabled, loading, user, auth, providers } = useAuth();
  const container = useRef(null);

  useEffect(() => {
    if (!enabled || !auth || user || !container.current) return undefined;

    const ui = firebaseuiAuth.AuthUI.getInstance()
      || new firebaseuiAuth.AuthUI(auth);
    ui.start(container.current, {
      signInFlow: 'popup',
      signInOptions: signInOptions(providers),
      callbacks: {
        signInSuccessWithAuthResult: () => false,
      },
    });

    return () => {
      try {
        ui.reset();
      } catch {
        // FirebaseUI may already be reset by a previous gate.
      }
    };
  }, [enabled, auth, user, providers]);

  if (!enabled) return children;
  if (loading) return <p className="auth-loading">Loading sign-in…</p>;
  if (user) return children;

  return (
    <main className="auth-shell">
      <h1>Notifications</h1>
      <p>Sign in to manage your scheduled notifications.</p>
      <div ref={container} data-testid="sign-in-container" />
    </main>
  );
}
