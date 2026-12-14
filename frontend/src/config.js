const ALLOWED_PROVIDERS = new Set(['google.com', 'password', 'github.com']);

function fail(message) {
  return { config: null, error: `Configuration error: ${message}` };
}

export function loadConfig(source = globalThis) {
  const raw = source?.__APP_CONFIG__;
  if (!raw || typeof raw !== 'object') {
    return fail('window.__APP_CONFIG__ is missing');
  }

  const protocol = source?.location?.protocol || 'https:';
  const secure = protocol === 'https:';

  let api;
  let ws;
  try {
    api = new URL(raw.apiBaseUrl);
    ws = new URL(raw.wsBaseUrl);
  } catch {
    return fail('API and WebSocket URLs must be absolute URLs');
  }

  if (typeof raw.apiBaseUrl !== 'string' || typeof raw.wsBaseUrl !== 'string') {
    return fail('API and WebSocket URLs must be absolute URLs');
  }
  if (raw.apiBaseUrl.endsWith('/') || raw.wsBaseUrl.endsWith('/')) {
    return fail('API and WebSocket URLs must not end with a trailing slash');
  }
  if (!['http:', 'https:'].includes(api.protocol)) {
    return fail('apiBaseUrl must use http or https');
  }

  if (secure && api.protocol !== 'https:') {
    return fail('apiBaseUrl must use https when the page is served over https');
  }

  if (ws.protocol === 'https:') {
    ws.protocol = 'wss:';
  } else if (ws.protocol === 'http:') {
    ws.protocol = 'ws:';
  } else if (!['ws:', 'wss:'].includes(ws.protocol)) {
    return fail('wsBaseUrl must use ws, wss, http, or https');
  }

  if (secure && ws.protocol !== 'wss:') {
    return fail('wsBaseUrl must use wss when the page is served over https');
  }
  if (ws.host !== api.host) {
    return fail('WebSocket host must match the API host');
  }

  let auth = null;
  if (raw.auth) {    if (!raw.auth.apiKey || !raw.auth.appId || !raw.auth.authDomain) {
      return fail('auth requires apiKey, authDomain, and appId');
    }
    const providers = raw.auth.providers || [];
    if (providers.includes('anonymous')) {
      return fail('anonymous auth providers are not allowed');
    }
    for (const provider of providers) {
      if (!ALLOWED_PROVIDERS.has(provider)) {
        return fail(`unknown auth provider: ${provider}`);
      }
    }
    if (!providers.includes('google.com') || !providers.includes('password')) {
      return fail('auth providers must include google.com and password');
    }
    auth = { ...raw.auth, providers: [...providers] };
  } else if (secure) {
    return fail('auth settings are required when the page is served over https');
  }

  let fcm = null;
  if (raw.fcm) {
    if (!raw.fcm.projectId || !raw.fcm.vapidPublicKey) {
      return fail('fcm requires projectId and vapidPublicKey');
    }
    fcm = {
      projectId: raw.fcm.projectId,
      vapidPublicKey: raw.fcm.vapidPublicKey,
      messagingSenderId: raw.fcm.messagingSenderId || raw.fcm.projectId,
    };
  }

  return {
    config: {
      apiBaseUrl: raw.apiBaseUrl,
      wsBaseUrl: ws.toString().replace(/\/$/, ''),
      auth,
      authMode: auth ? 'identity-platform' : 'disabled',
      fcm,
    },
    error: null,
  };
}
