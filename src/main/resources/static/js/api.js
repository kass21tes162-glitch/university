// Thin fetch wrapper: CSRF header, JSON handling, 401 redirect, readable errors.
export class ApiError extends Error {
  constructor(status, message, errors) {
    super(message);
    this.status = status;
    this.errors = errors || null;
  }
}

function cookie(name) {
  const m = document.cookie.split('; ').find((c) => c.startsWith(name + '='));
  return m ? decodeURIComponent(m.split('=')[1]) : null;
}

async function ensureCsrf() {
  if (!cookie('XSRF-TOKEN')) {
    await fetch('/api/auth/csrf', { credentials: 'same-origin' });
  }
}

const AUTH_PATHS = ['/api/auth/login', '/api/auth/csrf'];

export async function request(path, { method = 'GET', json, form, body, headers = {}, blob = false, retry = true } = {}) {
  const opts = { method, credentials: 'same-origin', headers: { Accept: 'application/json', ...headers } };
  if (method !== 'GET' && method !== 'HEAD') {
    await ensureCsrf();
    const token = cookie('XSRF-TOKEN');
    if (token) opts.headers['X-XSRF-TOKEN'] = token;
  }
  if (json !== undefined) {
    opts.headers['Content-Type'] = 'application/json';
    opts.body = JSON.stringify(json);
  } else if (form) {
    opts.headers['Content-Type'] = 'application/x-www-form-urlencoded';
    opts.body = new URLSearchParams(form).toString();
  } else if (body) {
    opts.body = body; // FormData: the browser sets the multipart boundary
  }

  let res;
  try {
    res = await fetch(path, opts);
  } catch (e) {
    throw new ApiError(0, 'Cannot reach the server. Check your connection and try again.');
  }

  if (res.ok) {
    if (blob) return res.blob();
    if (res.status === 204) return null;
    const ct = res.headers.get('content-type') || '';
    return ct.includes('json') ? res.json() : res.text();
  }

  let data = null;
  try { data = await res.json(); } catch (e) { /* not json */ }
  const message = (data && data.message) || 'Request failed (' + res.status + ').';

  if (res.status === 403 && retry && (/security token/i.test(message) || /access denied/i.test(message))) {
    await fetch('/api/auth/csrf', { credentials: 'same-origin' });
    return request(path, { method, json, form, body, headers, blob, retry: false });
  }
  const publicPage = ['/', '/index.html', '/login.html', '/register.html', '/forgot-password.html', '/user/submit-incident.html'].includes(window.location.pathname);
  if (res.status === 401 && !AUTH_PATHS.includes(path) && !publicPage) {
    window.location.href = '/login.html?expired=1';
    throw new ApiError(401, message);
  }
  throw new ApiError(res.status, message, data && data.errors);
}

export const get = (p) => request(p);
export const post = (p, json) => request(p, { method: 'POST', json });
export const put = (p, json) => request(p, { method: 'PUT', json });
export const patch = (p, json) => request(p, { method: 'PATCH', json });
export const del = (p) => request(p, { method: 'DELETE' });

export function query(params) {
  const q = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== '') q.set(k, v);
  });
  const s = q.toString();
  return s ? '?' + s : '';
}

export async function downloadFile(path, filename) {
  const blob = await request(path, { blob: true });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 2000);
}

export async function login(email, password) {
  await ensureCsrf();
  return request('/api/auth/login', { method: 'POST', form: { email, password } });
}

export async function logout(queryParam = 'out=1') {
  try { localStorage.removeItem('ucsirs_last_activity'); } catch (e) { /* storage disabled */ }
  try { await request('/api/auth/logout', { method: 'POST' }); } catch (e) { /* already signed out */ }
  window.location.href = '/login.html?' + queryParam;
}
