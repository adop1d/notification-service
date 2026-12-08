import { describe, expect, it } from 'vitest';
import { loadConfig } from '../src/config.js';

const CLOUD_AUTH = {
  apiKey: 'public-api-key',
  authDomain: 'notifications-prod.firebaseapp.com',
  projectId: 'notifications-prod',
  appId: '1:123:web:abc',
  providers: ['google.com', 'password', 'github.com'],
};

function source(config, protocol = 'https:') {
  return { __APP_CONFIG__: config, location: { protocol } };
}

function cloudConfig(overrides = {}) {
  return {
    apiBaseUrl: 'https://api.notifications-prod.dev',
    wsBaseUrl: 'wss://api.notifications-prod.dev',
    auth: CLOUD_AUTH,
    ...overrides,
  };
}

describe('runtime configuration', () => {
  it('accepts a complete cloud configuration', () => {
    const result = loadConfig(source(cloudConfig()));

    expect(result.error).toBeNull();
    expect(result.config.apiBaseUrl).toBe('https://api.notifications-prod.dev');
    expect(result.config.wsBaseUrl).toBe('wss://api.notifications-prod.dev');
    expect(result.config.auth).toEqual(CLOUD_AUTH);
    expect(result.config.authMode).toBe('identity-platform');
  });

  it('accepts local configuration without auth and exposes disabled mode', () => {
    const result = loadConfig(
      source(
        {
          apiBaseUrl: 'http://localhost:8080',
          wsBaseUrl: 'ws://localhost:8080',
        },
        'http:',
      ),
    );

    expect(result.error).toBeNull();
    expect(result.config.apiBaseUrl).toBe('http://localhost:8080');
    expect(result.config.wsBaseUrl).toBe('ws://localhost:8080');
    expect(result.config.auth).toBeNull();
    expect(result.config.authMode).toBe('disabled');
  });

  it('returns a renderable error instead of a relative fallback when config is missing', () => {
    const result = loadConfig({ location: { protocol: 'https:' } });

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/configuration/i);
  });

  it('rejects relative API and WebSocket URLs', () => {
    const result = loadConfig(
      source({
        apiBaseUrl: '/api',
        wsBaseUrl: '/ws',
        auth: CLOUD_AUTH,
      }),
    );

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/absolute/i);
  });

  it('derives wss when the configured WebSocket URL uses https', () => {
    const result = loadConfig(
      source(cloudConfig({ wsBaseUrl: 'https://api.notifications-prod.dev' })),
    );

    expect(result.error).toBeNull();
    expect(result.config.wsBaseUrl).toBe('wss://api.notifications-prod.dev');
  });

  it('rejects insecure WebSocket URLs under HTTPS', () => {
    const result = loadConfig(
      source(cloudConfig({ wsBaseUrl: 'ws://api.notifications-prod.dev' })),
    );

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/wss/i);
  });

  it('rejects a WebSocket host that does not match the API host', () => {
    const result = loadConfig(source(cloudConfig({ wsBaseUrl: 'wss://socket.example.com' })));

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/host/i);
  });

  it('rejects trailing slashes', () => {
    const result = loadConfig(
      source(cloudConfig({ apiBaseUrl: 'https://api.notifications-prod.dev/' })),
    );

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/trailing/i);
  });

  it('requires auth settings under HTTPS', () => {
    const result = loadConfig(source(cloudConfig({ auth: undefined })));

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/auth/i);
  });

  it('requires Google and password providers', () => {
    const result = loadConfig(
      source(
        cloudConfig({
          auth: { ...CLOUD_AUTH, providers: ['github.com'] },
        }),
      ),
    );

    expect(result.config).toBeNull();
    expect(result.error).toMatch(/google\.com|password/i);
  });

  it('rejects unknown or anonymous auth providers', () => {
    const unknown = loadConfig(
      source(
        cloudConfig({
          auth: { ...CLOUD_AUTH, providers: ['google.com', 'password', 'anonymous'] },
        }),
      ),
    );
    expect(unknown.config).toBeNull();
    expect(unknown.error).toMatch(/anonymous|unknown/i);
  });

  it('requires an auth API key and app id when auth is enabled', () => {
    const missing = loadConfig(
      source(
        cloudConfig({
          auth: { ...CLOUD_AUTH, apiKey: '', appId: '' },
        }),
      ),
    );
    expect(missing.config).toBeNull();
    expect(missing.error).toMatch(/apiKey|appId/i);
  });
});
