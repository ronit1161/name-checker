import { useEffect, useRef, useState } from 'react';
import { checkUsernameAvailability } from '../services/usernameService.js';

const INITIAL_RESULT = {
  username: '',
  status: 'idle',
  available: null,
  message: '',
  latencyMs: null,
  lookup: null,
  refreshToken: 0,
};

export function useUsernameAvailability(username, validationError, debounceDelay, refreshToken = 0) {
  const [result, setResult] = useState(INITIAL_RESULT);
  const [metrics, setMetrics] = useState({
    requestsSent: 0,
    checks: 0,
    totalLatencyMs: 0,
    cacheHits: 0,
    dbReadsAvoided: 0,
  });
  const sequence = useRef(0);

  useEffect(() => {
    const requestSequence = ++sequence.current;

    if (username.length === 0 || validationError) {
      return undefined;
    }

    setResult({ username, status: 'waiting', available: null, message: '', latencyMs: null, lookup: null, refreshToken });

    const controller = new AbortController();
    const timeoutId = window.setTimeout(async () => {
      setResult({ username, status: 'checking', available: null, message: '', latencyMs: null, lookup: null, refreshToken });
      setMetrics((current) => ({ ...current, requestsSent: current.requestsSent + 1 }));
      const requestStartedAt = performance.now();
      try {
        const response = await checkUsernameAvailability(username, controller.signal);
        if (!controller.signal.aborted && sequence.current === requestSequence) {
          const latencyMs = performance.now() - requestStartedAt;
          setResult({
            username,
            status: response.available ? 'available' : 'taken',
            available: response.available,
            message: '',
            latencyMs: Math.round(latencyMs),
            lookup: {
              source: response.lookupSource,
              cacheStatus: response.cacheStatus,
              bloomStatus: response.bloomStatus,
              databaseQueried: response.databaseQueried,
              backendLatencyMs: response.backendLatencyMs,
            },
            refreshToken,
          });
          setMetrics((current) => ({
            ...current,
            checks: current.checks + 1,
            totalLatencyMs: current.totalLatencyMs + latencyMs,
            cacheHits: current.cacheHits + (response.lookupSource === 'CACHE' ? 1 : 0),
            dbReadsAvoided: current.dbReadsAvoided
              + (response.lookupSource === 'CACHE' || response.lookupSource === 'BLOOM_FILTER' ? 1 : 0),
          }));
        }
      } catch (error) {
        if (controller.signal.aborted || sequence.current !== requestSequence) {
          return;
        }
        const networkFailure = error instanceof TypeError;
        setResult({
          username,
          status: networkFailure ? 'network-error' : 'server-error',
          available: null,
          message: networkFailure
            ? 'Unable to reach the checker. Check that the backend is running and try again.'
            : error.message || 'The username could not be checked. Please try again.',
          latencyMs: Math.round(performance.now() - requestStartedAt),
          lookup: null,
          refreshToken,
        });
      }
    }, debounceDelay);

    return () => {
      window.clearTimeout(timeoutId);
      controller.abort();
    };
  }, [username, validationError, debounceDelay, refreshToken]);

  if (username.length === 0) {
    return { ...INITIAL_RESULT, metrics: metricsView(metrics) };
  }
  if (validationError) {
    return {
      username,
      status: 'invalid',
      available: null,
      message: validationError,
      latencyMs: null,
      lookup: null,
      refreshToken,
      metrics: metricsView(metrics),
    };
  }
  if (result.username !== username || result.refreshToken !== refreshToken) {
    return {
      username,
      status: 'waiting',
      available: null,
      message: '',
      latencyMs: null,
      lookup: null,
      refreshToken,
      metrics: metricsView(metrics),
    };
  }
  return { ...result, metrics: metricsView(metrics) };
}

function metricsView(metrics) {
  return {
    ...metrics,
    averageLatencyMs: metrics.checks > 0 ? metrics.totalLatencyMs / metrics.checks : null,
  };
}
