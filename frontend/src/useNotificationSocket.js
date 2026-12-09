import { useEffect, useRef, useState } from 'react';

const RETRY_MS = 2000;
const MAX_CONSECUTIVE_FAILURES = 5;

let socketBaseUrl = '';
let tokenProvider = null;

export function configureSocket({ wsBaseUrl = '', getToken = null }) {
  const url = new URL(wsBaseUrl);
  if (url.protocol === 'https:') url.protocol = 'wss:';
  if (url.protocol === 'http:') url.protocol = 'ws:';
  socketBaseUrl = url.toString().replace(/\/$/, '');
  tokenProvider = getToken;
}

/**
 * Opens the notification WebSocket for a userId, retries every 2 seconds after
 * a close, and reloads the list (onOpen) on every successful open so deliveries
 * missed while offline are reconciled.
 *
 * Returns `{ status, lastConnectedAt, retryCount, retryNow }`:
 * - status: 'connecting' | 'connected' | 'reconnecting' | 'disconnected' | 'idle'
 * - lastConnectedAt: timestamp of the last successful open, or null
 * - retryCount: consecutive failed connection attempts
 * - retryNow: clears the pending delay and attempts immediately
 */
export function useNotificationSocket(userId, onMessage, onOpen) {
  const [status, setStatus] = useState('idle');
  const [lastConnectedAt, setLastConnectedAt] = useState(null);
  const [retryCount, setRetryCount] = useState(0);
  const onMessageRef = useRef(onMessage);
  const onOpenRef = useRef(onOpen);
  onMessageRef.current = onMessage;
  onOpenRef.current = onOpen;

  const socketRef = useRef(null);
  const retryTimerRef = useRef(null);
  const stoppedRef = useRef(false);
  const hasConnectedRef = useRef(false);
  const consecutiveFailuresRef = useRef(0);
  const currentStatusRef = useRef(status);
  currentStatusRef.current = status;

  const connectRef = useRef(async () => {
    if (stoppedRef.current) return;
    const next = hasConnectedRef.current ? 'reconnecting' : 'connecting';
    setStatus(next);
    currentStatusRef.current = next;

    let token = null;
    try {
      token = tokenProvider ? await tokenProvider() : null;
    } catch {
      if (stoppedRef.current) return;
      consecutiveFailuresRef.current += 1;
      setRetryCount(consecutiveFailuresRef.current);
      if (consecutiveFailuresRef.current >= MAX_CONSECUTIVE_FAILURES) {
        setStatus('disconnected');
        currentStatusRef.current = 'disconnected';
        return;
      }
      retryTimerRef.current = setTimeout(connectRef.current, RETRY_MS);
      return;
    }
    if (stoppedRef.current) return;

    const url = `${socketBaseUrl}/ws/notifications?userId=${encodeURIComponent(userId)}`;
    socketRef.current = token
      ? new WebSocket(url, ['bearer', token])
      : new WebSocket(url);

    socketRef.current.onopen = () => {
      if (stoppedRef.current) return;
      hasConnectedRef.current = true;
      consecutiveFailuresRef.current = 0;
      setRetryCount(0);
      setLastConnectedAt(Date.now());
      setStatus('connected');
      currentStatusRef.current = 'connected';
      onOpenRef.current?.();
    };
    socketRef.current.onmessage = (event) => {
      if (stoppedRef.current) return;
      try {
        onMessageRef.current?.(JSON.parse(event.data));
      } catch {
        // Ignore malformed frames; the list reload reconciles state.
      }
    };
    socketRef.current.onclose = () => {
      if (stoppedRef.current) return;
      consecutiveFailuresRef.current += 1;
      setRetryCount(consecutiveFailuresRef.current);
      if (consecutiveFailuresRef.current >= MAX_CONSECUTIVE_FAILURES) {
        setStatus('disconnected');
        currentStatusRef.current = 'disconnected';
        return;
      }
      setStatus('reconnecting');
      currentStatusRef.current = 'reconnecting';
      retryTimerRef.current = setTimeout(connectRef.current, RETRY_MS);
    };
  });

  const retryNow = () => {
    clearTimeout(retryTimerRef.current);
    consecutiveFailuresRef.current = 0;
    setRetryCount(0);
    connectRef.current();
  };

  useEffect(() => {
    stoppedRef.current = false;
    if (!userId) {
      setStatus('idle');
      setRetryCount(0);
      currentStatusRef.current = 'idle';
      return undefined;
    }

    connectRef.current();

    const handleOnline = () => {
      if (stoppedRef.current) return;
      if (currentStatusRef.current === 'disconnected') {
        consecutiveFailuresRef.current = 0;
        setRetryCount(0);
        setStatus('connecting');
        currentStatusRef.current = 'connecting';
        connectRef.current();
      }
    };
    const handleOffline = () => {
      if (stoppedRef.current) return;
      if (currentStatusRef.current === 'connected') {
        setStatus('disconnected');
        currentStatusRef.current = 'disconnected';
        setRetryCount(consecutiveFailuresRef.current + 1);
      }
    };

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);

    return () => {
      stoppedRef.current = true;
      clearTimeout(retryTimerRef.current);
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      if (socketRef.current) {
        socketRef.current.onopen = null;
        socketRef.current.onmessage = null;
        socketRef.current.onclose = null;
        socketRef.current.close();
      }
    };
  }, [userId]);

  return {
    status,
    lastConnectedAt,
    retryCount,
    retryNow,
  };
}
