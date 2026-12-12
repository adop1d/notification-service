const ALLOWED = ['google.com', 'password', 'github.com'];

export function isAuthEnabled(auth) {
  return Boolean(auth && auth.apiKey && auth.appId);
}

export function signInOptions(providers = []) {
  if (providers.includes('anonymous')) {
    throw new Error('anonymous sign-in is not allowed');
  }
  for (const provider of providers) {
    if (!ALLOWED.includes(provider)) {
      throw new Error(`unknown auth provider: ${provider}`);
    }
  }

  const options = ['google.com', 'password'];
  if (providers.includes('github.com')) {
    options.push('github.com');
  }
  return options;
}
