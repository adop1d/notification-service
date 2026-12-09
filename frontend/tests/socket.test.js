import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { act, waitFor, renderHook } from '@testing-library/react';
import { configureSocket, useNotificationSocket } from '../src/useNotificationSocket.js';

const RETRY_MS = 2000;

class FakeWebSocket {
  static instances = [];

  constructor(url, protocols) {
    this.url = url;
    this.protocols = protocols;
    this.readyState = 0;
    this.onopen = null;
    this.onmessage = null;
    this.onclose = null;
    FakeWebSocket.instances.push(this);
  }

  open() {
    this.readyState = 1;
    this.onopen?.({});
  }
  message(raw) {
    this.onmessage?.({ data: raw });
  }
  emitClose() {
    this.readyState = 3;
    this.onclose?.({});
  }

  close() {
    this.readyState = 3;
  }
}

describe('useNotificationSocket (new contract)', () => {
  let getToken;

  beforeEach(() => {
    vi.useFakeTimers();
    FakeWebSocket.instances = [];
    global.WebSocket = FakeWebSocket;
    getToken = vi.fn(async () => 'token-1');
    configureSocket({ wsBaseUrl: 'https://api.notifications-prod.dev', getToken });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('returns the status object with status, lastConnectedAt, retryCount, retryNow', async () => {
    const { result } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    const socket = FakeWebSocket.instances[0];
    expect(socket.url).toBe(
      'wss://api.notifications-prod.dev/ws/notifications?userId=alice',
    );
    expect(socket.protocols).toEqual(['bearer', 'token-1']);
    expect(result.current.status).toBe('connecting');
    expect(typeof result.current.retryNow).toBe('function');
    expect(result.current.lastConnectedAt).toBeNull();
    expect(result.current.retryCount).toBe(0);

    act(() => socket.open());
    expect(result.current.status).toBe('connected');
    expect(result.current.lastConnectedAt).toBeGreaterThan(0);
  });

  it('transitions to disconnected after five consecutive failed attempts', async () => {
    getToken.mockRejectedValue(new Error('no token'));
    const { result } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    for (let i = 0; i < 5; i += 1) {
      await act(async () => {
        await vi.advanceTimersByTimeAsync(RETRY_MS);
      });
    }
    expect(result.current.status).toBe('disconnected');
    expect(result.current.retryCount).toBe(5);
  });

  it('goes disconnected when the browser goes offline', async () => {
    const { result } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    act(() => FakeWebSocket.instances[0].open());
    expect(result.current.status).toBe('connected');

    act(() => {
      Object.defineProperty(navigator, 'onLine', { value: false, writable: true });
      window.dispatchEvent(new Event('offline'));
    });
    await waitFor(() => expect(result.current.status).toBe('disconnected'));
  });

  it('reconnects when the browser comes back online', async () => {
    const { result } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    act(() => FakeWebSocket.instances[0].open());
    expect(result.current.status).toBe('connected');

    act(() => {
      Object.defineProperty(navigator, 'onLine', { value: false, writable: true });
      window.dispatchEvent(new Event('offline'));
    });
    await waitFor(() => expect(result.current.status).toBe('disconnected'));

    act(() => {
      Object.defineProperty(navigator, 'onLine', { value: true, writable: true });
      window.dispatchEvent(new Event('online'));
    });
    await waitFor(() => expect(result.current.status).toBe('reconnecting'));
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(2));
  });

  it('retryNow resets the delay and attempts immediately', async () => {
    getToken
      .mockResolvedValueOnce('token-1')
      .mockResolvedValueOnce('token-2');
    const { result } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    act(() => FakeWebSocket.instances[0].open());
    act(() => FakeWebSocket.instances[0].emitClose());

    act(() => {
      result.current.retryNow();
    });
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(2));
    expect(FakeWebSocket.instances[1].protocols).toEqual(['bearer', 'token-2']);
    act(() => FakeWebSocket.instances[1].open());
    expect(result.current.status).toBe('connected');
  });

  it('gives up after five consecutive closed connections', async () => {
    const { result } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));

    for (let i = 0; i < 5; i += 1) {
      act(() => FakeWebSocket.instances.at(-1).emitClose());
      await act(async () => {
        await vi.advanceTimersByTimeAsync(RETRY_MS);
      });
    }

    expect(result.current.status).toBe('disconnected');
    expect(result.current.retryCount).toBe(5);
  });

  it('cleans up the socket, retry timer, and window listeners on unmount', async () => {
    const removeListener = vi.spyOn(window, 'removeEventListener');
    const { unmount } = renderHook(() =>
      useNotificationSocket('alice', vi.fn(), vi.fn()),
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    const socket = FakeWebSocket.instances[0];
    act(() => socket.open());

    unmount();

    expect(socket.onopen).toBeNull();
    expect(socket.onmessage).toBeNull();
    expect(socket.onclose).toBeNull();
    expect(socket.readyState).toBe(3);
    expect(removeListener).toHaveBeenCalledWith('online', expect.any(Function));
    expect(removeListener).toHaveBeenCalledWith('offline', expect.any(Function));

    await act(async () => {
      await vi.advanceTimersByTimeAsync(RETRY_MS * 2);
    });
    expect(FakeWebSocket.instances).toHaveLength(1);
  });

  it('ignores malformed frames', async () => {
    const onMessage = vi.fn();
    renderHook(() => useNotificationSocket('alice', onMessage, vi.fn()));
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    act(() => FakeWebSocket.instances[0].open());
    act(() => FakeWebSocket.instances[0].message('{not json'));
    expect(onMessage).not.toHaveBeenCalled();
  });

  it('does not connect without a userId', () => {
    const { result } = renderHook(() => useNotificationSocket('', vi.fn(), vi.fn()));
    expect(result.current.status).toBe('idle');
    expect(FakeWebSocket.instances).toHaveLength(0);
  });
});
