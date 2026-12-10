// ==========================================
// RECILE / DC - CENTRAL API SERVICE
// ==========================================

export const API_URL = (
  import.meta.env.VITE_API_URL || 'http://localhost:8080'
).replace(/\/+$/, '');
const TOKEN_KEY = 'token';
const REFRESH_TOKEN_KEY = 'doffice_refresh_token';
export const SESSION_UNLOCK_KEY = 'doffice_session_unlocked';
const GROUP_TOKENS_KEY = 'doffice_group_access_tokens';
const memoryGroupTokens = {};

function readGroupTokensMap() {
  try {
    const raw = sessionStorage.getItem(GROUP_TOKENS_KEY);
    if (!raw) return { ...memoryGroupTokens };
    const parsed = JSON.parse(raw);
    return typeof parsed === 'object' && parsed !== null
      ? { ...parsed, ...memoryGroupTokens }
      : { ...memoryGroupTokens };
  } catch {
    return { ...memoryGroupTokens };
  }
}

export function getGroupAccessToken(groupId) {
  if (!groupId) return '';
  const map = readGroupTokensMap();
  return map[String(groupId)] || '';
}

export function setGroupAccessToken(groupId, token) {
  if (!groupId || !token) return;
  const k = String(groupId);
  memoryGroupTokens[k] = token;
  try {
    const current = readGroupTokensMap();
    current[k] = token;
    sessionStorage.setItem(GROUP_TOKENS_KEY, JSON.stringify(current));
  } catch {
    // Fallback to in-memory map if sessionStorage unavailable
  }
}

export function clearGroupAccessToken(groupId) {
  if (!groupId) return;
  const k = String(groupId);
  delete memoryGroupTokens[k];
  try {
    const current = readGroupTokensMap();
    delete current[k];
    sessionStorage.setItem(GROUP_TOKENS_KEY, JSON.stringify(current));
  } catch {
    // Ignore storage errors
  }
}

export function clearAllGroupAccessTokens() {
  for (const k of Object.keys(memoryGroupTokens)) {
    delete memoryGroupTokens[k];
  }
  try {
    sessionStorage.removeItem(GROUP_TOKENS_KEY);
  } catch {
    // Ignore storage errors
  }
}

export function getAllGroupAccessTokensHeader() {
  return Object.values(readGroupTokensMap()).filter(Boolean).join(',');
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY);
}

export function getRefreshToken() {
  return localStorage.getItem(REFRESH_TOKEN_KEY);
}

function saveToken(token) {
  if (!token) {
    throw new Error('Login successful, but no JWT token was received.');
  }
  const cleanToken = token.replace(/^Bearer\s+/i, '').trim();
  localStorage.setItem(TOKEN_KEY, cleanToken);
}

function saveSession(data) {
  const token = extractToken(data);
  if (!token) {
    throw new Error('Authentication response did not contain a JWT token.');
  }
  saveToken(token);
  if (data?.refreshToken) {
    localStorage.setItem(REFRESH_TOKEN_KEY, String(data.refreshToken));
  }
}

export function logout() {
  const rt = getRefreshToken();
  if (rt) {
    fetch(`${API_URL}/api/auth/logout`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: rt }),
    }).catch(() => {});
  }
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(REFRESH_TOKEN_KEY);
  localStorage.removeItem('brainora_user');
  sessionStorage.removeItem(SESSION_UNLOCK_KEY);
  clearAllGroupAccessTokens();
}

function handleUnauthorized() {
  logout();
  window.dispatchEvent(new Event('brainora:unauthorized'));
}

let activeRefreshPromise = null;

export async function tryRefreshAccessToken() {
  const rt = getRefreshToken();
  if (!rt) return null;
  if (activeRefreshPromise) return activeRefreshPromise;

  activeRefreshPromise = (async () => {
    try {
      const response = await fetch(`${API_URL}/api/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: rt }),
      });
      if (!response.ok) {
        if (response.status === 401 || response.status === 403) {
          handleUnauthorized();
        }
        return null;
      }
      const data = await response.json();
      saveSession(data);
      return data;
    } catch {
      return null;
    } finally {
      activeRefreshPromise = null;
    }
  })();

  return activeRefreshPromise;
}

function httpError(message, status, payload = null) {
  const error = new Error(message);
  error.status = status;
  if (payload && typeof payload === 'object') {
    if (payload.code) error.code = payload.code;
    if (payload.groupId != null) error.groupId = payload.groupId;
    if (payload.groupName) error.groupName = payload.groupName;
    if (payload.joinRequired != null) error.joinRequired = Boolean(payload.joinRequired);
    if (payload.inviteCode) error.inviteCode = payload.inviteCode;
  }
  return error;
}

async function request(endpoint, options = {}) {
  const {
    auth = false,
    headers = {},
    body,
    timeoutMs = 60000,
    _retried = false,
    groupId = null,
    ...fetchOptions
  } = options;

  const requestHeaders = { ...headers };

  if (groupId != null) {
    const gt = getGroupAccessToken(groupId);
    if (gt) requestHeaders['X-Group-Access-Token'] = gt;
  }

  if (auth) {
    let token = getToken();
    if (!token && getRefreshToken()) {
      await tryRefreshAccessToken();
      token = getToken();
    }
    if (!token) {
      throw new Error('Authentication token not found. Please log in again.');
    }
    requestHeaders.Authorization = `Bearer ${token}`;
  }

  if (body !== undefined && !(body instanceof FormData)) {
    requestHeaders['Content-Type'] = 'application/json';
  }

  const controller = new AbortController();
  const timerId = timeoutMs > 0 ? window.setTimeout(() => controller.abort(), timeoutMs) : null;
  if (fetchOptions.signal) {
    fetchOptions.signal.addEventListener?.('abort', () => controller.abort(), { once: true });
  }

  let response;
  try {
    response = await fetch(`${API_URL}${endpoint}`, {
      ...fetchOptions,
      signal: controller.signal,
      headers: requestHeaders,
      body:
        body === undefined
          ? undefined
          : body instanceof FormData
            ? body
            : JSON.stringify(body),
    });
  } catch (error) {
    if (error?.name === 'AbortError') {
      throw new Error('Server request timed out. If the host is waking up, please wait a moment and try again.');
    }
    console.error('API connection error:', error);
    throw new Error(
      `Cannot connect to backend at ${API_URL}. Check whether Spring Boot is running and CORS is configured.`
    );
  } finally {
    if (timerId) window.clearTimeout(timerId);
  }

  const text = await response.text();
  let data = null;

  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = text;
    }
  }

  if (!response.ok) {
    const message =
      typeof data === 'object' && data !== null
        ? data.message || data.error || data.detail
        : data;

    if (response.status === 401 && auth) {
      if (!_retried && getRefreshToken()) {
        const refreshed = await tryRefreshAccessToken();
        if (refreshed?.token) {
          return request(endpoint, { ...options, _retried: true });
        }
      }
      handleUnauthorized();
      throw httpError('Session expired or invalid token. Please log out and log in again.', 401);
    }

    if (response.status === 403) {
      throw httpError(
        message || 'You do not have permission to perform this action.',
        403,
        data
      );
    }

    if (response.status === 413) {
      throw httpError('The uploaded file is too large. Please choose a smaller file.', 413, data);
    }

    if (response.status === 422) {
      throw httpError(
        message || 'The uploaded resource is unreadable or does not meet quality requirements.',
        422,
        data
      );
    }

    throw httpError(message || `Request failed (${response.status})`, response.status, data);
  }

  const refreshedGroupToken = response.headers.get('X-Refreshed-Group-Token');
  if (refreshedGroupToken) {
    const targetGroupId = groupId ?? data?.id ?? data?.group?.id;
    if (targetGroupId) {
      setGroupAccessToken(targetGroupId, refreshedGroupToken);
    }
  }

  return data;
}

function extractToken(data) {
  return (
    data?.token ||
    data?.accessToken ||
    data?.access_token ||
    data?.jwt ||
    data?.data?.token ||
    data?.data?.accessToken ||
    data?.data?.access_token ||
    data?.data?.jwt ||
    null
  );
}

// ==========================================
// AUTHENTICATION APIs
// ==========================================

export async function login(credentials) {
  const data = await request('/api/auth/login', {
    method: 'POST',
    body: credentials,
  });

  if (data?.token && !data?.requiresCode) {
    saveSession(data);
  }
  return data;
}

export async function verifyLoginWithCode(challengeToken, code) {
  const data = await request('/api/auth/login/verify', {
    method: 'POST',
    body: { challengeToken, code },
  });

  saveSession(data);
  return data;
}

export function getRegistrationStatus() {
  return request('/api/auth/registration-status', {
    method: 'GET',
  });
}

export function startRegistration(userData) {
  return request('/api/auth/register/start', {
    method: 'POST',
    body: userData,
  });
}

export async function verifyRegistration(pendingId, code) {
  const data = await request('/api/auth/register/verify', {
    method: 'POST',
    body: { pendingId, code },
  });
  saveSession(data);
  return data;
}

export function unlockAppWithCode(code) {
  return request('/api/auth/unlock', {
    method: 'POST',
    body: { code },
    auth: true,
    timeoutMs: 65000,
  });
}

export function changeLoginCode(payload) {
  return request('/api/auth/change-login-code', {
    method: 'POST',
    body: payload,
    auth: true,
  });
}

// ==========================================
// STUDY RESOURCE APIs
// ==========================================

export async function uploadResource(resource) {
  if (!resource || !resource.file) {
    throw new Error('Please select a file to upload.');
  }

  const formData = new FormData();
  formData.append('title', resource.title);
  formData.append('file', resource.file);

  return request('/api/resources/upload', {
    method: 'POST',
    body: formData,
    auth: true,
  });
}

export function compressPdfResource(file, preset = 'balanced', onProgress = null) {
  if (!file) {
    return Promise.reject(new Error('Please select a PDF file to compress.'));
  }

  return new Promise((resolve, reject) => {
    const sendXhr = (jwt, retried = false) => {
      const formData = new FormData();
      formData.append('file', file);
      formData.append('preset', preset);

      const xhr = new XMLHttpRequest();
      xhr.open('POST', `${API_URL}/api/resources/compress-pdf`);
      xhr.responseType = 'blob';
      if (jwt) xhr.setRequestHeader('Authorization', `Bearer ${jwt}`);

      xhr.upload.onprogress = (ev) => {
        if (typeof onProgress === 'function' && ev.lengthComputable && ev.total > 0) {
          onProgress(Math.min(70, Math.round((ev.loaded / ev.total) * 70)));
        }
      };

      xhr.onload = async () => {
        if (xhr.status === 401 && !retried && getRefreshToken()) {
          const refreshed = await tryRefreshAccessToken();
          if (refreshed?.token) {
            sendXhr(refreshed.token, true);
            return;
          }
        }

        const blob = xhr.response;
        if (xhr.status >= 200 && xhr.status < 300 && blob) {
          if (typeof onProgress === 'function') onProgress(100);
          const originalSize = Number(xhr.getResponseHeader('X-Original-Size')) || file.size;
          const compressedSize = Number(xhr.getResponseHeader('X-Compressed-Size')) || blob.size;
          const headerSaved = xhr.getResponseHeader('X-Saved-Percent');
          const savedPercent =
            headerSaved !== null && headerSaved !== ''
              ? Number(headerSaved)
              : originalSize > 0 && compressedSize < originalSize
                ? Math.max(0, Math.round(((originalSize - compressedSize) * 100) / originalSize))
                : 0;
          const imagesOptimized = Number(xhr.getResponseHeader('X-Images-Optimized')) || 0;
          const alreadyOptimized =
            xhr.getResponseHeader('X-Already-Optimized') === 'true' || compressedSize >= originalSize;

          const baseName = file.name.replace(/\.pdf$/i, '').replace(/-compressed$/i, '');
          const outName = alreadyOptimized ? file.name : `${baseName}-compressed.pdf`;
          const outFile = alreadyOptimized
            ? file
            : new File([blob], outName, { type: 'application/pdf', lastModified: Date.now() });

          resolve({
            file: outFile,
            originalSize,
            compressedSize,
            savedPercent,
            imagesOptimized,
            alreadyOptimized,
          });
          return;
        }

        let errMsg = `PDF compression failed (${xhr.status})`;
        if (blob && typeof blob.text === 'function') {
          try {
            const text = await blob.text();
            const parsed = JSON.parse(text);
            errMsg = parsed?.message || parsed?.error || parsed?.detail || errMsg;
          } catch {
            // Keep default message
          }
        }
        reject(httpError(errMsg, xhr.status));
      };

      xhr.onerror = () => reject(new Error('Network error while compressing PDF.'));
      xhr.ontimeout = () => reject(new Error('PDF compression timed out. Try a smaller file or Stronger preset.'));
      xhr.timeout = 120000;
      xhr.send(formData);
    };

    const jwt = getToken();
    if (!jwt && getRefreshToken()) {
      tryRefreshAccessToken().then((r) => sendXhr(r?.token || '', true));
    } else {
      sendXhr(jwt, false);
    }
  });
}

export function uploadResourceWithProgress({ title, file, onProgress }) {
  return new Promise((resolve, reject) => {
    const token = getToken();
    if (!token) {
      reject(new Error('Authentication token not found. Please log in again.'));
      return;
    }
    if (!file) {
      reject(new Error('Please select a file to upload.'));
      return;
    }

    const formData = new FormData();
    formData.append('title', title || file.name);
    formData.append('file', file);

    const xhr = new XMLHttpRequest();
    xhr.open('POST', `${API_URL}/api/resources/upload`);
    xhr.setRequestHeader('Authorization', `Bearer ${token}`);

    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable && onProgress) {
        onProgress(Math.round((event.loaded / event.total) * 100));
      }
    };

    xhr.onload = () => {
      let data = null;
      try {
        data = xhr.responseText ? JSON.parse(xhr.responseText) : null;
      } catch {
        data = null;
      }
      if (xhr.status === 401) {
        handleUnauthorized();
        reject(httpError('Session expired. Please log in again.', 401));
        return;
      }
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve(data);
      } else {
        reject(httpError(data?.message || data?.error || `Upload failed (${xhr.status}).`, xhr.status));
      }
    };

    xhr.onerror = () => {
      reject(new Error('Network error during file upload.'));
    };

    xhr.send(formData);
  });
}

export function getResources() {
  return request('/api/resources', {
    method: 'GET',
    auth: true,
  });
}

export function getMyUploads() {
  return request('/api/resources/my-uploads', {
    method: 'GET',
    auth: true,
  });
}

export function getResource(id) {
  return request(`/api/resources/${id}`, {
    method: 'GET',
    auth: true,
  });
}

export function deleteResource(id) {
  return request(`/api/resources/${id}`, {
    method: 'DELETE',
    auth: true,
  });
}

// ==========================================
// PREVIEW AND DOWNLOAD
// ==========================================

export async function getResourceFileBlob(id, action = 'preview') {
  if (!['preview', 'download'].includes(action)) {
    throw new Error('Invalid resource action.');
  }

  const token = getToken();
  if (!token) {
    throw new Error('Please log in to access this resource.');
  }

  let response;
  try {
    response = await fetch(`${API_URL}/api/resources/${id}/${action}`, {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
    });
  } catch {
    throw new Error('Cannot connect to the backend. Please check whether the server is running.');
  }

  if (!response.ok) {
    if (response.status === 401) throw new Error('Session expired. Please log in again.');
    if (response.status === 403) throw new Error('You do not have permission to access this resource.');
    throw new Error(`Unable to ${action} resource (${response.status}).`);
  }

  return response.blob();
}

export async function getResourcePreviewLink(id) {
  const data = await request(`/api/resources/${id}/preview-link`, {
    method: 'GET',
    auth: true,
  });

  if (!data?.url) {
    throw new Error('Unable to open this resource.');
  }

  return /^https?:\/\//i.test(data.url) ? data.url : `${API_URL}${data.url}`;
}

function withDownloadFlag(url) {
  if (!url.startsWith(API_URL)) return url;
  return `${url}${url.includes('?') ? '&' : '?'}download=1`;
}

export async function resolveResourceUrl(id, action = 'preview') {
  try {
    const link = await getResourcePreviewLink(id);
    return {
      url: action === 'download' ? withDownloadFlag(link) : link,
      revoke: null,
    };
  } catch (error) {
    const endpointMissing = [404, 405, 501].includes(error?.status);
    if (!endpointMissing) throw error;

    const blob = await getResourceFileBlob(id, action);
    const url = URL.createObjectURL(blob);
    return { url, revoke: () => URL.revokeObjectURL(url) };
  }
}

// ==========================================
// RATINGS
// ==========================================

export function rateResource(id, rating) {
  return request(`/api/ratings/${id}`, {
    method: 'POST',
    auth: true,
    body: { rating },
  });
}

export function getRatingSummaries() {
  return request('/api/ratings/summary', {
    method: 'GET',
    auth: true,
  });
}

// ==========================================
// NOTIFICATIONS & RESOURCE REQUESTS
// ==========================================

export function getNotifications() {
  return request('/api/notifications', {
    method: 'GET',
    auth: true,
  });
}

export async function getNotificationCount() {
  const data = await request('/api/notifications/count', {
    method: 'GET',
    auth: true,
  });
  return Number(data?.unreadCount) || 0;
}

export function markNotificationRead(id) {
  return request(`/api/notifications/${encodeURIComponent(id)}/read`, {
    method: 'POST',
    auth: true,
  });
}

export function markAllNotificationsRead() {
  return request('/api/notifications/read-all', {
    method: 'POST',
    auth: true,
  });
}

export function requestResource(id) {
  return request(`/api/resources/${encodeURIComponent(id)}/request`, {
    method: 'POST',
    auth: true,
  });
}

export function requestWantedResource({ title, department, semester, subject, details }) {
  return request('/api/resources/wanted', {
    method: 'POST',
    auth: true,
    body: { title, department, semester, subject, details },
  });
}

// ==========================================
// USERS & WHATSAPP-STYLE CHAT
// ==========================================

export function getUsers() {
  return request('/api/users', {
    method: 'GET',
    auth: true,
  });
}

export function getConversations() {
  return request('/api/chat/conversations', {
    method: 'GET',
    auth: true,
  });
}

export function getChatThread(otherUserId) {
  return request(`/api/chat/messages/${encodeURIComponent(otherUserId)}`, {
    method: 'GET',
    auth: true,
  });
}

export function sendChatMessage({ recipientId, content, taggedResourceIds = [] }) {
  return request('/api/chat/messages', {
    method: 'POST',
    auth: true,
    body: { recipientId, content, taggedResourceIds },
  });
}

export function editChatMessage(messageId, content) {
  return request(`/api/chat/messages/${encodeURIComponent(messageId)}`, {
    method: 'PATCH',
    auth: true,
    body: { content },
  });
}

export function deleteChatMessage(messageId) {
  return request(`/api/chat/messages/${encodeURIComponent(messageId)}`, {
    method: 'DELETE',
    auth: true,
  });
}

export function setDisappearingTimer(otherUserId, disappearAfterSeconds) {
  return request(`/api/chat/conversations/${encodeURIComponent(otherUserId)}/disappearing`, {
    method: 'PATCH',
    auth: true,
    body: { disappearAfterSeconds },
  });
}

export function lockChat(otherUserId, pin) {
  return request(`/api/chat/conversations/${encodeURIComponent(otherUserId)}/lock`, {
    method: 'POST',
    auth: true,
    body: { pin },
  });
}

export function verifyChatLock(otherUserId, pin) {
  return request(`/api/chat/conversations/${encodeURIComponent(otherUserId)}/lock/verify`, {
    method: 'POST',
    auth: true,
    body: { pin },
  });
}

export function removeChatLock(otherUserId, pin) {
  return request(`/api/chat/conversations/${encodeURIComponent(otherUserId)}/unlock`, {
    method: 'POST',
    auth: true,
    body: { pin },
  });
}

// ==========================================
// SPARK AI
// ==========================================

function browserTimezone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Kolkata';
  } catch {
    return 'Asia/Kolkata';
  }
}

export function getAiStatus() {
  return request('/api/ai/status', {
    method: 'GET',
    auth: true,
  });
}

export function askRecileAi({ prompt, resourceIds = [], history = [] }) {
  return request('/api/ai/ask', {
    method: 'POST',
    auth: true,
    body: { prompt, resourceIds, history, timezone: browserTimezone() },
  });
}

export function executeAiAction(actionId, edits = {}) {
  return request(`/api/ai/actions/${encodeURIComponent(actionId)}/execute`, {
    method: 'POST',
    auth: true,
    body: { edits },
  });
}

export function cancelAiAction(actionId) {
  return request(`/api/ai/actions/${encodeURIComponent(actionId)}/cancel`, {
    method: 'POST',
    auth: true,
  });
}

export async function streamSparkAi({
  prompt,
  resourceIds = [],
  history = [],
  signal,
  onToken,
  onDone,
  onError,
}) {
  const token = getToken();
  if (!token) {
    throw new Error('Authentication token not found. Please log in again.');
  }

  let response;
  try {
    response = await fetch(`${API_URL}/api/ai/stream`, {
      method: 'POST',
      signal,
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
      },
      body: JSON.stringify({
        prompt,
        resourceIds,
        history,
        timezone: browserTimezone(),
      }),
    });
  } catch (err) {
    if (err?.name === 'AbortError') return;
    throw new Error('Could not reach Spark AI right now. Check your connection and try again.');
  }

  if (response.status === 401) {
    handleUnauthorized();
    throw httpError('Session expired. Please log in again.', 401);
  }

  if (!response.ok) {
    const fallbackMsg =
      response.status === 429
        ? 'Spark AI is temporarily rate-limited. Please wait a moment and retry.'
        : 'Spark AI is unavailable right now. Please try again.';
    throw httpError(fallbackMsg, response.status);
  }

  if (!response.body) {
    const fallback = await askRecileAi({ prompt, resourceIds, history });
    if (fallback?.answer && onToken) onToken(fallback.answer);
    if (onDone) onDone({ attachedResources: fallback?.attachedResources || [] });
    return;
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let finished = false;

  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;

      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split(/\r?\n/);
      buffer = lines.pop() ?? '';

      for (const line of lines) {
        if (!line.startsWith('data:')) continue;
        const jsonText = line.slice(5).trim();
        if (!jsonText) continue;

        let evt;
        try {
          evt = JSON.parse(jsonText);
        } catch {
          continue;
        }

        if (evt.token !== undefined && onToken) {
          onToken(evt.token);
        }
        if (evt.error) {
          finished = true;
          if (onError) onError(evt.error, Boolean(evt.retryable));
          return;
        }
        if (evt.done) {
          finished = true;
          if (onDone) onDone(evt);
          return;
        }
      }
    }

    if (!finished && onDone) {
      onDone({ attachedResources: [] });
    }
  } catch (err) {
    if (err?.name === 'AbortError') return;
    throw new Error('Connection interrupted while streaming response. Please try again.');
  }
}

// ==========================================
// GROUPS / CLASSROOMS
// ==========================================

export function getGroups() {
  const tokensHeader = getAllGroupAccessTokensHeader();
  return request('/api/groups', {
    method: 'GET',
    auth: true,
    headers: tokensHeader ? { 'X-Group-Access-Tokens': tokensHeader } : {},
  });
}

export async function createGroup({
  name,
  description,
  memberIds = [],
  privateGroup = false,
  bannerColor = '',
}) {
  const created = await request('/api/groups', {
    method: 'POST',
    auth: true,
    body: { name, description, memberIds, privateGroup, bannerColor },
  });
  if (created?.refreshedGroupToken && created?.id) {
    setGroupAccessToken(created.id, created.refreshedGroupToken);
  }
  return created;
}

export async function unlockPrivateGroup(groupId, code) {
  const res = await request(`/api/groups/${encodeURIComponent(groupId)}/unlock`, {
    method: 'POST',
    auth: true,
    body: { code },
  });
  if (res?.groupAccessToken) {
    setGroupAccessToken(groupId, res.groupAccessToken);
  }
  return res;
}

export async function setGroupPrivacy(groupId, privateGroup) {
  const res = await request(`/api/groups/${encodeURIComponent(groupId)}/privacy`, {
    method: 'PATCH',
    auth: true,
    groupId,
    body: { privateGroup },
  });
  if (res?.locked) {
    clearGroupAccessToken(groupId);
  }
  return res;
}

export function resolveSafeMediaUrl(rawUrl) {
  if (!rawUrl || typeof rawUrl !== 'string') return '';
  const trimmed = rawUrl.trim();
  if (!trimmed) return '';
  if (trimmed.startsWith('blob:') || /^data:image\/(png|jpeg|webp);base64,/i.test(trimmed)) {
    return trimmed;
  }
  if (trimmed.startsWith('/api/')) {
    return `${API_URL}${trimmed}`;
  }
  try {
    const parsed = new URL(trimmed);
    const apiOrigin = new URL(API_URL, window.location.origin).origin;
    if (
      parsed.origin === apiOrigin ||
      parsed.origin === window.location.origin ||
      (parsed.protocol === 'https:' && parsed.hostname.endsWith('.cloudinary.com')) ||
      parsed.protocol === 'https:'
    ) {
      return parsed.href;
    }
  } catch {
    return '';
  }
  return '';
}

export function uploadGroupBanner(groupId, file, thumbFile = null, onProgress = null) {
  const formData = new FormData();
  formData.append('file', file);
  if (thumbFile) {
    formData.append('thumb', thumbFile);
  }
  if (typeof onProgress !== 'function') {
    return request(`/api/groups/${encodeURIComponent(groupId)}/banner`, {
      method: 'POST',
      auth: true,
      groupId,
      body: formData,
    });
  }

  return new Promise((resolve, reject) => {
    const sendXhr = (jwt, retried = false) => {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', `${API_URL}/api/groups/${encodeURIComponent(groupId)}/banner`);
      if (jwt) xhr.setRequestHeader('Authorization', `Bearer ${jwt}`);
      const gt = getGroupAccessToken(groupId);
      if (gt) xhr.setRequestHeader('X-Group-Access-Token', gt);

      xhr.upload.onprogress = (ev) => {
        if (ev.lengthComputable && ev.total > 0) {
          onProgress(Math.round((ev.loaded / ev.total) * 100));
        }
      };

      xhr.onload = async () => {
        let data = null;
        try {
          data = xhr.responseText ? JSON.parse(xhr.responseText) : null;
        } catch {
          data = xhr.responseText;
        }
        if (xhr.status === 401 && !retried && getRefreshToken()) {
          const refreshed = await tryRefreshAccessToken();
          if (refreshed?.token) {
            sendXhr(refreshed.token, true);
            return;
          }
        }
        if (xhr.status >= 200 && xhr.status < 300) {
          const refreshedGroupToken = xhr.getResponseHeader('X-Refreshed-Group-Token');
          if (refreshedGroupToken) {
            setGroupAccessToken(groupId, refreshedGroupToken);
          }
          resolve(data);
          return;
        }
        const msg =
          typeof data === 'object' && data !== null
            ? data.message || data.error || data.detail
            : data;
        reject(httpError(msg || `Banner upload failed (${xhr.status})`, xhr.status, data));
      };

      xhr.onerror = () => reject(new Error('Network error while uploading banner.'));
      xhr.ontimeout = () => reject(new Error('Banner upload timed out.'));
      xhr.timeout = 60000;
      xhr.send(formData);
    };

    const jwt = getToken();
    if (!jwt && getRefreshToken()) {
      tryRefreshAccessToken().then((r) => sendXhr(r?.token || '', true));
    } else {
      sendXhr(jwt, false);
    }
  });
}

export function resetGroupBanner(groupId) {
  return request(`/api/groups/${encodeURIComponent(groupId)}/banner`, {
    method: 'DELETE',
    auth: true,
    groupId,
  });
}

export async function fetchGroupBannerBlobUrl(groupId) {
  const token = getToken();
  if (!token) return null;
  const response = await fetch(`${API_URL}/api/groups/${encodeURIComponent(groupId)}/banner`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!response.ok) return null;
  const blob = await response.blob();
  return URL.createObjectURL(blob);
}

export function getGroupDetail(id) {
  return request(`/api/groups/${encodeURIComponent(id)}`, {
    method: 'GET',
    auth: true,
    groupId: id,
  });
}

export async function deleteGroup(id) {
  await request(`/api/groups/${encodeURIComponent(id)}`, {
    method: 'DELETE',
    auth: true,
    groupId: id,
  });
  clearGroupAccessToken(id);
}

export async function leaveGroup(id) {
  await request(`/api/groups/${encodeURIComponent(id)}/leave`, {
    method: 'POST',
    auth: true,
  });
  clearGroupAccessToken(id);
}

export function deleteTodoItem(itemId, groupId = null) {
  return request(`/api/groups/todos/${encodeURIComponent(itemId)}`, {
    method: 'DELETE',
    auth: true,
    groupId,
  });
}

export async function joinGroupByCode(inviteCode, code = null) {
  const detail = await request(`/api/groups/join/${encodeURIComponent(inviteCode)}`, {
    method: 'POST',
    auth: true,
    body: code ? { code } : undefined,
  });
  if (detail?.refreshedGroupToken && detail?.id) {
    setGroupAccessToken(detail.id, detail.refreshedGroupToken);
  }
  return detail;
}

export function addGroupMembers(groupId, userIds) {
  return request(`/api/groups/${encodeURIComponent(groupId)}/members`, {
    method: 'POST',
    auth: true,
    groupId,
    body: { userIds },
  });
}

export function createGroupTask(groupId, payload) {
  return request(`/api/groups/${encodeURIComponent(groupId)}/tasks`, {
    method: 'POST',
    auth: true,
    groupId,
    body: payload,
  });
}

export function toggleTodoItem(itemId, groupId = null) {
  return request(`/api/groups/todos/${encodeURIComponent(itemId)}/toggle`, {
    method: 'POST',
    auth: true,
    groupId,
  });
}

export function addTodoItem(taskId, label, groupId = null) {
  return request(`/api/groups/tasks/${encodeURIComponent(taskId)}/todos`, {
    method: 'POST',
    auth: true,
    groupId,
    body: { label },
  });
}

export function toggleTaskCompletion(taskId, groupId = null) {
  return request(`/api/groups/tasks/${encodeURIComponent(taskId)}/complete`, {
    method: 'POST',
    auth: true,
    groupId,
  });
}

export function deleteGroupTask(taskId, groupId = null) {
  return request(`/api/groups/tasks/${encodeURIComponent(taskId)}`, {
    method: 'DELETE',
    auth: true,
    groupId,
  });
}

// ==========================================
// REMINDERS
// ==========================================

export function getReminders() {
  return request('/api/reminders', {
    method: 'GET',
    auth: true,
  });
}

export function createReminder(payload) {
  return request('/api/reminders', {
    method: 'POST',
    auth: true,
    body: {
      ...payload,
      timezone: payload?.timezone || browserTimezone(),
    },
  });
}

export function updateReminder(id, payload) {
  return request(`/api/reminders/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    auth: true,
    body: {
      ...payload,
      timezone: payload?.timezone || browserTimezone(),
    },
  });
}

export function deleteReminder(id) {
  return request(`/api/reminders/${encodeURIComponent(id)}`, {
    method: 'DELETE',
    auth: true,
  });
}

// ==========================================
// PROFILE, AVATAR & NOTIFICATIONS / WEB PUSH
// ==========================================

const avatarBlobCache = new Map();

export function clearAvatarBlobCache() {
  for (const entry of avatarBlobCache.values()) {
    if (entry?.objectUrl) URL.revokeObjectURL(entry.objectUrl);
  }
  avatarBlobCache.clear();
}

export function fetchAuthorizedAvatarUrl(avatarPath) {
  if (!avatarPath) return Promise.resolve('');
  if (avatarPath.startsWith('data:') || avatarPath.startsWith('blob:')) {
    return Promise.resolve(avatarPath);
  }
  const fullUrl = avatarPath.startsWith('http') ? avatarPath : `${API_URL}${avatarPath}`;
  const cached = avatarBlobCache.get(fullUrl);
  if (cached?.objectUrl) return Promise.resolve(cached.objectUrl);
  if (cached?.promise) return cached.promise;

  const promise = (async () => {
    const token = getToken();
    if (!token) return '';
    let res = await fetch(fullUrl, { headers: { Authorization: `Bearer ${token}` } });
    if (res.status === 401 && getRefreshToken()) {
      const refreshed = await tryRefreshAccessToken();
      if (refreshed?.token) {
        res = await fetch(fullUrl, { headers: { Authorization: `Bearer ${refreshed.token}` } });
      }
    }
    if (!res.ok) return '';
    const blob = await res.blob();
    const objectUrl = URL.createObjectURL(blob);
    avatarBlobCache.set(fullUrl, { objectUrl });
    return objectUrl;
  })().catch(() => {
    avatarBlobCache.delete(fullUrl);
    return '';
  });

  avatarBlobCache.set(fullUrl, { promise });
  return promise;
}

export function getMyProfile() {
  return request('/api/users/me', { method: 'GET', auth: true });
}

export function updateMyProfile({ name, mobile }) {
  return request('/api/users/me', {
    method: 'PUT',
    auth: true,
    body: { name, mobile },
  });
}

export function uploadUserAvatar(file, thumbFile = null) {
  const formData = new FormData();
  formData.append('file', file);
  if (thumbFile) {
    formData.append('thumb', thumbFile);
  }
  return request('/api/users/me/avatar', {
    method: 'POST',
    auth: true,
    body: formData,
  });
}

export function deleteUserAvatar() {
  return request('/api/users/me/avatar', {
    method: 'DELETE',
    auth: true,
  });
}

export function sendTestEmail() {
  return request('/api/notifications/test-email', {
    method: 'POST',
    auth: true,
  });
}

export function getVapidPublicKey() {
  return request('/api/push/vapid-key', {
    method: 'GET',
    auth: true,
  });
}

export function subscribeWebPush(subscriptionJson) {
  return request('/api/push/subscribe', {
    method: 'POST',
    auth: true,
    body: subscriptionJson,
  });
}

export function unsubscribeWebPush(endpoint) {
  return request('/api/push/unsubscribe', {
    method: 'POST',
    auth: true,
    body: { endpoint },
  });
}

export function sendTestPush() {
  return request('/api/push/test', {
    method: 'POST',
    auth: true,
  });
}

export function markReminderDone(id) {
  return request(`/api/reminders/${id}/done`, {
    method: 'POST',
    auth: true,
  });
}

export function undoReminderDone(id) {
  return request(`/api/reminders/${id}/undo`, {
    method: 'POST',
    auth: true,
  });
}

export function cancelReminder(id) {
  return request(`/api/reminders/${id}/cancel`, {
    method: 'POST',
    auth: true,
  });
}

export function snoozeReminder(id, { minutes = 10, preset = null } = {}) {
  return request(`/api/reminders/${id}/snooze`, {
    method: 'POST',
    auth: true,
    body: { minutes, preset },
  });
}

export function resendReminderDelivery(reminderId, deliveryId) {
  return request(`/api/reminders/${reminderId}/deliveries/${deliveryId}/resend`, {
    method: 'POST',
    auth: true,
  });
}

export function executeEmailReminderDone(token) {
  return request('/api/reminders/email-done', {
    method: 'POST',
    body: { token },
  });
}

export function executeEmailReminderSnooze(token, minutes = 10) {
  return request('/api/reminders/email-snooze', {
    method: 'POST',
    body: { token, minutes },
  });
}

export function listNotes(trashed = false) {
  return request(`/api/notes?trashed=${trashed ? 'true' : 'false'}`, {
    auth: true,
  });
}

export function getNote(id) {
  return request(`/api/notes/${id}`, {
    auth: true,
  });
}

export function createNote(payload = {}) {
  return request('/api/notes', {
    method: 'POST',
    auth: true,
    body: payload,
  });
}

export function updateNote(id, payload = {}) {
  return request(`/api/notes/${id}`, {
    method: 'PATCH',
    auth: true,
    body: payload,
  });
}

export function trashNote(id) {
  return request(`/api/notes/${id}/trash`, {
    method: 'POST',
    auth: true,
  });
}

export function restoreNote(id) {
  return request(`/api/notes/${id}/restore`, {
    method: 'POST',
    auth: true,
  });
}

export function deleteNotePermanently(id) {
  return request(`/api/notes/${id}`, {
    method: 'DELETE',
    auth: true,
  });
}

export function uploadNoteImage(file) {
  const formData = new FormData();
  formData.append('file', file);
  return request('/api/notes/images', {
    method: 'POST',
    auth: true,
    body: formData,
  });
}

export async function fetchAuthorizedNoteImageUrl(pathOrUrl) {
  if (!pathOrUrl) return '';
  if (pathOrUrl.startsWith('data:') || pathOrUrl.startsWith('blob:')) return pathOrUrl;
  const endpoint = pathOrUrl.startsWith('http')
    ? pathOrUrl
    : `${API_URL}${pathOrUrl.startsWith('/') ? '' : '/'}${pathOrUrl}`;
  let token = getToken();
  if (!token && getRefreshToken()) {
    await tryRefreshAccessToken();
    token = getToken();
  }
  const res = await fetch(endpoint, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });
  if (!res.ok) {
    throw new Error('Unable to load image');
  }
  const blob = await res.blob();
  return URL.createObjectURL(blob);
}
