import { useEffect, useRef } from 'react';
import { useAuth } from './AuthProvider.jsx';
import { loadFirebaseUI } from './firebaseui.js';

export function SignInGate({ children }) {
  const { enabled, loading, user, auth, providers } = useAuth();
  const container = useRef(null);

  useEffect(() => {
    if (!enabled || !auth || user || !container.current) return undefined;

    let mounted = true;
    (async () => {
      try {
        const firebaseui = await loadFirebaseUI();
        if (!mounted) return;
        const ui =
          firebaseui.AuthUI.getInstance() ||
          new firebaseui.AuthUI(auth);
        ui.start(container.current, {
          signInFlow: 'popup',
          signInOptions: providers,
          callbacks: {
            signInSuccessWithAuthResult: () => false,
          },
        });
      } catch {
        // FirebaseUI unavailable: keep the gate closed until it loads.
      }
    })();

    return () => {
      mounted = false;
    };
  }, [enabled, auth, user, providers]);

  if (!enabled) return children;
  if (loading) return <p className="auth-loading">Iniciando sesión…</p>;
  if (user) return children;

  return (
    <main className="auth-shell" role="dialog" aria-modal="true" aria-labelledby="auth-title">
      <h1 id="auth-title">Notificaciones</h1>
      <p>Inicia sesión para gestionar tus notificaciones programadas.</p>
      <div ref={container} data-testid="sign-in-container" />
    </main>
  );
}
