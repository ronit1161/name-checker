export class ApiRequestError extends Error {
  constructor(message, status) {
    super(message);
    this.name = 'ApiRequestError';
    this.status = status;
  }
}

async function readError(response, fallbackMessage) {
  const body = await response.json().catch(() => null);
  return body?.message || fallbackMessage;
}

export async function checkUsernameAvailability(username, signal) {
  const url = new URL('/api/v1/usernames/availability', window.location.origin);
  url.searchParams.set('username', username);

  const response = await fetch(url, { signal, headers: { Accept: 'application/json' } });
  if (!response.ok) {
    const fallback = response.status >= 500
      ? 'The checker is having trouble right now. Please try again shortly.'
      : 'The username could not be checked. Please try again.';
    throw new ApiRequestError(await readError(response, fallback), response.status);
  }

  const result = await response.json();
  if (typeof result?.available !== 'boolean') {
    throw new ApiRequestError('The checker returned an unexpected response. Please try again.', response.status);
  }
  const rawBackendLatency = response.headers.get('X-Username-Backend-Latency-Ms');
  const backendLatencyMs = rawBackendLatency === null ? Number.NaN : Number(rawBackendLatency);
  return {
    ...result,
    lookupSource: response.headers.get('X-Username-Availability-Source') || 'UNKNOWN',
    cacheStatus: response.headers.get('X-Username-Cache-Status') || 'UNKNOWN',
    bloomStatus: response.headers.get('X-Username-Bloom-Status') || 'UNKNOWN',
    databaseQueried: response.headers.get('X-Username-Database-Queried') === 'true',
    backendLatencyMs: Number.isFinite(backendLatencyMs) ? backendLatencyMs : null,
  };
}

export async function registerUsername(username) {
  const response = await fetch(new URL('/api/v1/users/register', window.location.origin), {
    method: 'POST',
    headers: {
      Accept: 'application/json',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ username }),
  });

  if (!response.ok) {
    const fallback = response.status === 409
      ? 'Username is already taken'
      : response.status >= 500
        ? 'Registration is unavailable right now. Please try again shortly.'
        : 'Please check the username and try again.';
    throw new ApiRequestError(await readError(response, fallback), response.status);
  }

  const result = await response.json();
  if (typeof result?.message !== 'string') {
    throw new ApiRequestError('Registration returned an unexpected response.', response.status);
  }
  return result;
}
