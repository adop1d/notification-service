import { describe, it, expect, vi, beforeEach } from 'vitest';
import { screen } from '@testing-library/react';

const loaded = vi.hoisted(() => ({ app: false, auth: false }));
const configureApi = vi.hoisted(() => vi.fn());

vi.mock('../src/api.js', () => ({ configureApi }));
vi.mock('../src/App.jsx', () => {
  loaded.app = true;
  return { default: () => null };
});
vi.mock('../src/auth/AuthProvider.jsx', () => {
  loaded.auth = true;
  return { AuthProvider: ({ children }) => children };
});

describe('Runtime config failure (config-error.test.jsx)', () => {
  beforeEach(() => {
    vi.resetModules();
    configureApi.mockClear();
    document.body.innerHTML = '<div id="root"></div>';
    window.__APP_CONFIG__ = {
      apiBaseUrl: '/api',
      wsBaseUrl: '/ws',
      auth: { apiKey: 'secret-key' },
    };
  });

  it('renders the blocking Spanish screen with raw detail behind details and no endpoint fallback', async () => {
    await import('../src/main.jsx');

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(/no pudimos iniciar la aplicación/i);
    expect(alert).toHaveTextContent(/no está configurada correctamente/i);
    expect(alert).not.toHaveTextContent(/configuration error/i);

    const details = screen.getByText('Detalles técnicos').closest('details');
    expect(details).toHaveTextContent(/must be absolute/i);

    // No guessed endpoint, no dashboard, no secret leaked.
    expect(configureApi).not.toHaveBeenCalled();
    expect(document.body).not.toHaveTextContent(/localhost/i);
    expect(document.body).not.toHaveTextContent('secret-key');
    expect(loaded.app).toBe(false);
    expect(loaded.auth).toBe(false);
  });
});
