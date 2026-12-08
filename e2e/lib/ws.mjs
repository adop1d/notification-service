export class TimeoutError extends Error {
  constructor(message) {
    super(message);
    this.name = 'TimeoutError';
  }
}

const DEFAULT_TIMEOUT_MS = Number(process.env.E2E_TIMEOUT_MS || 20000);

let baseUrl = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
let wsUrlOverride = process.env.WS_URL ? process.env.WS_URL.replace(/\/$/, '') : null;
let defaultToken = process.env.E2E_TOKEN || '';

/** Point the client at another environment; used by staging/production E2E. */
export function configure({ baseUrl: url, token, wsUrl } = {}) {
  if (url) baseUrl = url.replace(/\/$/, '');
  if (wsUrl) wsUrlOverride = wsUrl.replace(/\/$/, '');
  if (token !== undefined) defaultToken = token;
}

function wsBase() {
  if (wsUrlOverride) return wsUrlOverride;
  return baseUrl.replace(/^http/, 'ws');
}

export class WsClient {
  constructor(userId, token = defaultToken) {
    this.url = `${wsBase()}/ws/notifications?userId=${encodeURIComponent(userId)}`;
    this.protocols = token ? ['bearer', token] : undefined;
    this.messages = [];
    this.waiters = [];
    this.socket = null;
    this.closed = false;
  }

  open(timeoutMs = DEFAULT_TIMEOUT_MS) {
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        reject(new TimeoutError(`WebSocket open timed out after ${timeoutMs}ms (${this.url})`));
      }, timeoutMs);

      try {
        this.socket = this.protocols
          ? new WebSocket(this.url, this.protocols)
          : new WebSocket(this.url);
      } catch (error) {
        clearTimeout(timer);
        reject(error);
        return;
      }

      this.socket.onopen = () => {
        clearTimeout(timer);
        resolve();
      };
      this.socket.onerror = () => {
        clearTimeout(timer);
        reject(new Error(`WebSocket error (${this.url})`));
      };
      this.socket.onclose = () => {
        this.closed = true;
        const error = new Error('WebSocket closed before delivery');
        for (const waiter of this.waiters.splice(0)) {
          clearTimeout(waiter.timer);
          waiter.reject(error);
        }
      };
      this.socket.onmessage = (event) => {
        let message;
        try {
          message = JSON.parse(event.data);
        } catch {
          return;
        }
        const index = this.waiters.findIndex((waiter) => waiter.predicate(message));
        if (index >= 0) {
          const [waiter] = this.waiters.splice(index, 1);
          clearTimeout(waiter.timer);
          waiter.resolve(message);
        } else {
          this.messages.push(message);
        }
      };
    });
  }

  waitForMessage(predicate = () => true, timeoutMs = DEFAULT_TIMEOUT_MS) {
    const index = this.messages.findIndex(predicate);
    if (index >= 0) {
      const [message] = this.messages.splice(index, 1);
      return Promise.resolve(message);
    }
    return new Promise((resolve, reject) => {
      const waiter = { predicate, resolve, reject, timer: null };
      waiter.timer = setTimeout(() => {
        const at = this.waiters.indexOf(waiter);
        if (at >= 0) this.waiters.splice(at, 1);
        reject(new TimeoutError(`WebSocket delivery timed out after ${timeoutMs}ms`));
      }, timeoutMs);
      this.waiters.push(waiter);
    });
  }

  /** Non-blocking check used to prove no duplicate or post-cancel message arrived. */
  take(predicate = () => true) {
    const index = this.messages.findIndex(predicate);
    if (index < 0) return null;
    return this.messages.splice(index, 1)[0];
  }

  close() {
    this.closed = true;
    if (this.socket) {
      this.socket.onclose = null;
      this.socket.close();
      this.socket = null;
    }
  }
}
