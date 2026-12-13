const API_ROOT = '';
const ACCESS_KEY = 'procura.accessToken';
const REFRESH_KEY = 'procura.refreshToken';

export function getTokens() {
  return {
    accessToken: sessionStorage.getItem(ACCESS_KEY),
    refreshToken: sessionStorage.getItem(REFRESH_KEY),
  };
}

export function getAccessClaims() {
  const { accessToken } = getTokens();
  if (!accessToken) return {};
  try {
    const encoded = accessToken.split('.')[1];
    if (!encoded) return {};
    const normalized = encoded.replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized.padEnd(Math.ceil(normalized.length / 4) * 4, '=');
    const bytes = Uint8Array.from(atob(padded), (character) => character.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes));
  } catch {
    return {};
  }
}

export function saveTokens(pair) {
  if (!pair?.accessToken || !pair?.refreshToken) {
    throw new Error('Auth Service вернул неполный набор токенов.');
  }
  sessionStorage.setItem(ACCESS_KEY, pair.accessToken);
  sessionStorage.setItem(REFRESH_KEY, pair.refreshToken);
}

export function clearTokens() {
  sessionStorage.removeItem(ACCESS_KEY);
  sessionStorage.removeItem(REFRESH_KEY);
}

async function readResponse(response) {
  if (response.status === 204) return null;
  const contentType = response.headers.get('content-type') || '';
  if (contentType.includes('application/json')) {
    return response.json().catch(() => null);
  }
  return response.text().catch(() => '');
}

function errorFrom(status, body) {
  const message = body && typeof body === 'object'
    ? body.message || body.detail || body.error || body.code
    : body;
  const error = new Error(message || `Ошибка запроса (${status})`);
  error.status = status;
  error.payload = body;
  return error;
}

async function rawRequest(path, options = {}, token = null) {
  const headers = new Headers(options.headers || {});
  if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) headers.set('Authorization', `Bearer ${token}`);
  headers.set('X-Requested-With', 'XMLHttpRequest');

  const response = await fetch(`${API_ROOT}${path}`, {
    ...options,
    headers,
    credentials: 'same-origin',
  });
  const body = await readResponse(response);
  if (!response.ok) throw errorFrom(response.status, body);
  return body;
}

let refreshInFlight = null;

async function refreshAccessToken() {
  const { refreshToken } = getTokens();
  if (!refreshToken) throw new Error('Сессия завершилась. Войдите снова.');
  if (!refreshInFlight) {
    refreshInFlight = rawRequest('/api/v1/auth/refresh', {
      method: 'POST',
      body: JSON.stringify({ refreshToken }),
    })
      .then((pair) => {
        saveTokens(pair);
        return pair.accessToken;
      })
      .catch((error) => {
        clearTokens();
        throw error;
      })
      .finally(() => { refreshInFlight = null; });
  }
  return refreshInFlight;
}

export async function apiRequest(path, options = {}, requiresAuth = true) {
  const { accessToken } = getTokens();
  if (!requiresAuth) return rawRequest(path, options);
  if (!accessToken) throw new Error('Требуется авторизация.');

  try {
    return await rawRequest(path, options, accessToken);
  } catch (error) {
    if (error.status !== 401) throw error;
    const nextAccessToken = await refreshAccessToken();
    return rawRequest(path, options, nextAccessToken);
  }
}

export async function login(username, password) {
  const pair = await apiRequest('/api/v1/auth/login', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  }, false);
  saveTokens(pair);
  return pair;
}

export async function register(username, password) {
  const pair = await apiRequest('/api/v1/auth/register', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  }, false);
  saveTokens(pair);
  return pair;
}

export async function logout() {
  const { refreshToken } = getTokens();
  try {
    if (refreshToken) {
      await apiRequest('/api/v1/auth/logout', {
        method: 'POST',
        body: JSON.stringify({ refreshToken }),
      }, false);
    }
  } finally {
    clearTokens();
  }
}

export async function getCurrentUser() {
  return apiRequest('/api/me');
}

export async function getUserSummary(id) {
  return apiRequest(`/api/v1/users/${encodeURIComponent(id)}`);
}

export async function listPurchases() {
  return apiRequest('/api/v1/purchases');
}

export async function connectPurchaseEvents({ onEvent, onOpen, signal }) {
  const openStream = async (token) => fetch(`${API_ROOT}/api/v1/purchases/events`, {
    method: 'GET',
    headers: {
      Accept: 'text/event-stream',
      Authorization: `Bearer ${token}`,
      'X-Requested-With': 'XMLHttpRequest',
    },
    credentials: 'same-origin',
    cache: 'no-store',
    signal,
  });

  let { accessToken } = getTokens();
  if (!accessToken) throw new Error('Требуется авторизация.');

  let response = await openStream(accessToken);
  if (response.status === 401) {
    accessToken = await refreshAccessToken();
    response = await openStream(accessToken);
  }

  if (!response.ok) {
    const body = await readResponse(response);
    throw errorFrom(response.status, body);
  }
  if (!response.body) {
    throw new Error('Браузер не поддерживает потоковые обновления.');
  }

  onOpen?.();

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';

  const handleFrame = async (frame) => {
    let eventName = 'message';
    const data = [];

    for (const line of frame.split(/\\r?\\n/)) {
      if (line.startsWith('event:')) {
        eventName = line.slice(6).trim();
      } else if (line.startsWith('data:')) {
        data.push(line.slice(5).trimStart());
      }
    }

    if (eventName === 'purchase-updated' && data.length) {
      try {
        await onEvent?.(JSON.parse(data.join('\\n')));
      } catch (error) {
        console.error('Could not process purchase update event:', error);
      }
    }
  };

  try {
    while (!signal?.aborted) {
      const { value, done } = await reader.read();
      if (done) break;

      buffer += decoder.decode(value, { stream: true });
      const frames = buffer.split(/\\r?\\n\\r?\\n/);
      buffer = frames.pop() || '';

      for (const frame of frames) {
        if (frame.trim()) await handleFrame(frame);
      }
    }
  } finally {
    reader.releaseLock();
  }
}

export async function getPurchase(id) {
  return apiRequest(`/api/v1/purchases/${encodeURIComponent(id)}`);
}

export async function getPurchaseHistory(id) {
  return apiRequest(`/api/v1/purchases/${encodeURIComponent(id)}/history`);
}

export async function createPurchase(payload) {
  return apiRequest('/api/v1/purchases', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function runPurchaseAction(id, action) {
  const allowed = new Set(['submit', 'approve', 'stock-confirmation', 'delivery-confirmation']);
  if (!allowed.has(action)) throw new Error('Недопустимое действие.');
  return apiRequest(`/api/v1/purchases/${encodeURIComponent(id)}/${action}`, { method: 'POST' });
}
