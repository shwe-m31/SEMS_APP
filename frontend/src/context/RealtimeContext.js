import React, { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { useAuth } from './AuthContext';
import { notificationAPI } from '../services/api';

const RealtimeContext = createContext({
  connected: false,
  lastEvent: null,
  unreadCount: 0,
  refreshUnread: () => {},
});

const POLL_INTERVAL_MS = 45000;

const resolveSocketUrl = () => {
  const apiUrl = process.env.REACT_APP_API_URL || 'http://localhost:8080/api';
  try {
    const parsed = new URL(apiUrl);
    const protocol = parsed.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${protocol}//${parsed.host}/ws`;
  } catch (error) {
    return 'ws://localhost:8080/ws';
  }
};

export const RealtimeProvider = ({ children }) => {
  const { user } = useAuth();
  const [connected, setConnected] = useState(false);
  const [lastEvent, setLastEvent] = useState(null);
  const [unreadCount, setUnreadCount] = useState(0);
  const socketRef = useRef(null);
  const reconnectRef = useRef(null);
  const attemptsRef = useRef(0);
  const shouldReconnectRef = useRef(true);

  const refreshUnread = useCallback(async () => {
    if (!user) return;
    try {
      const response = await notificationAPI.getUnreadCount();
      setUnreadCount(response.data?.count ?? 0);
    } catch (error) {
      // The badge simply stays at its last known value if polling fails.
    }
  }, [user]);

  const handleEvent = useCallback((event) => {
    setLastEvent(event);
    if (event.event === 'NOTIFICATION') {
      setUnreadCount(prev => prev + 1);
    }
  }, []);

  useEffect(() => {
    refreshUnread();
  }, [refreshUnread]);

  useEffect(() => {
    if (!user) {
      shouldReconnectRef.current = false;
      if (socketRef.current) socketRef.current.close();
      setConnected(false);
      return undefined;
    }

    const token = localStorage.getItem('token');
    if (!token) return undefined;

    shouldReconnectRef.current = true;

    const connect = () => {
      try {
        const socket = new WebSocket(`${resolveSocketUrl()}?token=${encodeURIComponent(token)}`);
        socketRef.current = socket;

        socket.onopen = () => {
          attemptsRef.current = 0;
          setConnected(true);
        };

        socket.onmessage = (message) => {
          try {
            const parsed = JSON.parse(message.data);
            if (parsed.event && parsed.event !== 'PONG') handleEvent(parsed);
          } catch (error) {
            // Ignore malformed frames.
          }
        };

        socket.onclose = () => {
          setConnected(false);
          if (!shouldReconnectRef.current) return;
          const delay = Math.min(30000, 2000 * 2 ** attemptsRef.current);
          attemptsRef.current += 1;
          reconnectRef.current = setTimeout(connect, delay);
        };

        socket.onerror = () => {
          setConnected(false);
        };
      } catch (error) {
        setConnected(false);
      }
    };

    connect();

    return () => {
      shouldReconnectRef.current = false;
      if (reconnectRef.current) clearTimeout(reconnectRef.current);
      if (socketRef.current) socketRef.current.close();
    };
  }, [user, handleEvent]);

  // Fallback polling keeps notifications current if WebSocket is blocked by a proxy.
  useEffect(() => {
    if (!user) return undefined;
    const timer = setInterval(refreshUnread, POLL_INTERVAL_MS);
    return () => clearInterval(timer);
  }, [user, refreshUnread]);

  const value = {
    connected,
    lastEvent,
    unreadCount,
    refreshUnread,
  };

  return <RealtimeContext.Provider value={value}>{children}</RealtimeContext.Provider>;
};

export const useRealtime = () => useContext(RealtimeContext);

/**
 * Re-runs `callback` when a realtime event matching one of `eventNames` arrives.
 * Pass a module-level constant for `eventNames` so the subscription stays stable
 * and the page does not refetch on every render.
 */
export const useRealtimeRefresh = (eventNames, callback) => {
  const { lastEvent } = useRealtime();
  const callbackRef = useRef(callback);
  callbackRef.current = callback;

  useEffect(() => {
    if (!lastEvent || !eventNames.includes(lastEvent.event)) return;
    callbackRef.current();
  }, [lastEvent, eventNames]);
};
