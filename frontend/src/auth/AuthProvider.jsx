import { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { getApps, initializeApp } from 'firebase/app';
import { getAuth, onAuthStateChanged, signOut as firebaseSignOut } from 'firebase/auth';
import { isAuthEnabled } from './options.js';

const AuthContext = createContext({
  enabled: false,
  user: null,
  sub: null,
  getToken: async () => null,
  signOut: async () => {},
  auth: null,
});

function firebaseAuth(authConfig) {
  const { providers, ...firebaseConfig } = authConfig;
  const app = getApps().length ? getApps()[0] : initializeApp(firebaseConfig);
  return getAuth(app);
}

export function AuthProvider({ config, children }) {
  const authConfig = config?.auth;
  const enabled = isAuthEnabled(authConfig) && config?.authMode !== 'disabled';
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(enabled);
  const auth = useMemo(
    () => (enabled ? firebaseAuth(authConfig) : null),
    [enabled, authConfig],
  );

  useEffect(() => {
    if (!auth) {
      setLoading(false);
      return undefined;
    }
    return onAuthStateChanged(auth, (nextUser) => {
      setUser(nextUser);
      setLoading(false);
    });
  }, [auth]);

  const value = useMemo(
    () => ({
      enabled,
      loading,
      user,
      sub: user?.uid || null,
      providers: authConfig?.providers || [],
      auth,
      getToken: async () => (user ? user.getIdToken() : null),
      signOut: async () => {
        if (auth) await firebaseSignOut(auth);
      },
    }),
    [enabled, loading, user, auth, authConfig],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  return useContext(AuthContext);
}
