// Shared UI helpers. Every dynamic value is escaped before it is placed into HTML.
import { icon } from './icons.js';

const ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
export const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ESC[c]);

export const STATUS = {
  SUBMITTED: 'Submitted', UNDER_REVIEW: 'Under Review', ASSIGNED: 'Assigned',
  IN_PROGRESS: 'In Progress', RESOLVED: 'Resolved', CLOSED: 'Closed'
};
export const PRIORITY = { LOW: 'Low', MEDIUM: 'Medium', HIGH: 'High', CRITICAL: 'Critical' };
export const STATUS_COLORS = {
  SUBMITTED: '#38bdf8', UNDER_REVIEW: '#fbbf24', ASSIGNED: '#3b82f6',
  IN_PROGRESS: '#22d3ee', RESOLVED: '#34d399', CLOSED: '#94a3b8'
};
export const PRIORITY_COLORS = { LOW: '#94a3b8', MEDIUM: '#60a5fa', HIGH: '#fb923c', CRITICAL: '#f87171' };

export const statusBadge = (s) => `<span class="badge st-${esc(s)}">${esc(STATUS[s] || s)}</span>`;
export const priorityBadge = (p) => (p ? `<span class="badge pr-${esc(p)}">${esc(PRIORITY[p] || p)}</span>` : '<span class="faint">&mdash;</span>');

export function fmtDateTime(iso) {
  if (!iso) return '\u2014';
  return new Date(iso).toLocaleString(undefined, { year: 'numeric', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
}
export function fmtDate(iso) {
  if (!iso) return '\u2014';
  return new Date(iso).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' });
}
export function relTime(iso) {
  if (!iso) return '';
  const diff = (Date.now() - new Date(iso).getTime()) / 1000;
  if (diff < 60) return 'just now';
  if (diff < 3600) return Math.floor(diff / 60) + ' min ago';
  if (diff < 86400) return Math.floor(diff / 3600) + ' h ago';
  if (diff < 604800) return Math.floor(diff / 86400) + ' d ago';
  return fmtDate(iso);
}
export function formatBytes(n) {
  if (n < 1024) return n + ' B';
  if (n < 1048576) return (n / 1024).toFixed(0) + ' KB';
  return (n / 1048576).toFixed(1) + ' MB';
}
export const initials = (name) => (name || '?').split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0].toUpperCase()).join('');

export function debounce(fn, ms = 350) {
  let t;
  return (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); };
}

/** CSP forbids inline style attributes, so bar widths are applied through the CSSOM. */
export function applyWidths(root = document) {
  requestAnimationFrame(() => {
    root.querySelectorAll('[data-w]').forEach((el) => { el.style.width = el.dataset.w + '%'; });
    root.querySelectorAll('.sw[data-color]').forEach((el) => { el.style.background = el.dataset.color; });
  });
}

// ---------- toasts ----------
export function toast(message, type = 'info') {
  let box = document.querySelector('.toasts');
  if (!box) {
    box = document.createElement('div');
    box.className = 'toasts';
    box.setAttribute('role', 'status');
    box.setAttribute('aria-live', 'polite');
    document.body.appendChild(box);
  }
  const t = document.createElement('div');
  t.className = 'toast ' + type;
  t.textContent = message;
  box.appendChild(t);
  setTimeout(() => { t.style.opacity = '0'; t.style.transition = 'opacity .3s'; setTimeout(() => t.remove(), 300); }, 4200);
}

// ---------- loading / empty / error ----------
export function skeletonRows(n = 5) {
  return '<div class="stack-sm">' + Array.from({ length: n }, () => '<div class="skeleton skel-line"></div>').join('') + '</div>';
}
export function skeletonCards(n = 4) {
  return Array.from({ length: n }, () => '<div class="skeleton skel-block"></div>').join('');
}
export function emptyState(title, text, ic = 'inbox', actionHtml = '') {
  return `<div class="empty">${icon(ic)}<h3>${esc(title)}</h3><p>${esc(text)}</p>${actionHtml}</div>`;
}
export function errorState(message, retryId = 'retry') {
  return `<div class="empty">${icon('alert')}<h3>Something went wrong</h3><p>${esc(message)}</p><button class="btn btn-sm" id="${retryId}" type="button">Try again</button></div>`;
}
export function alertBox(type, message) {
  return `<div class="alert alert-${type}" role="alert">${esc(message)}</div>`;
}

export function setLoading(btn, on) {
  if (!btn) return;
  btn.classList.toggle('loading', on);
  btn.disabled = on;
}

// ---------- form errors ----------
export function clearErrors(form) {
  form.querySelectorAll('.field').forEach((f) => f.classList.remove('invalid'));
  form.querySelectorAll('.field-error').forEach((e) => { e.textContent = ''; });
}
export function showFieldErrors(form, errors) {
  let any = false;
  Object.entries(errors || {}).forEach(([name, msg]) => {
    const input = form.querySelector(`[name="${CSS.escape(name)}"]`);
    if (!input) return;
    const field = input.closest('.field');
    if (!field) return;
    field.classList.add('invalid');
    const err = field.querySelector('.field-error');
    if (err) err.textContent = msg;
    any = true;
  });
  return any;
}

// ---------- phone validation (max 12 digits) ----------
export function sanitizePhoneValue(raw) {
  const s = String(raw ?? '').replace(/[^0-9+()\-\s]/g, '');
  let out = '';
  let digits = 0;
  let truncated = false;
  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    if (ch === '+' && out.length > 0) continue;
    if (ch >= '0' && ch <= '9') {
      if (digits >= 12) { truncated = true; continue; }
      digits++;
    }
    out += ch;
  }
  return { value: out, digits, truncated };
}

export function validatePhone(raw, { required = false } = {}) {
  const trimmed = String(raw ?? '').trim();
  if (!trimmed) return required ? 'Phone number is required.' : null;
  if (!/^[0-9+()\-\s]+$/.test(trimmed)) {
    return 'Phone may contain digits, spaces, +, -, and () only.';
  }
  if (trimmed.indexOf('+') > 0 || (trimmed.indexOf('+') === 0 && trimmed.indexOf('+', 1) !== -1)) {
    return 'Plus sign (+) may only appear at the beginning of a phone number.';
  }
  const digits = trimmed.replace(/\D/g, '').length;
  if (digits > 12) return 'Phone number must not exceed 12 digits.';
  if (digits < 7) return 'Phone number must contain at least 7 digits.';
  return null;
}

export function enforcePhoneInput(input, { required = false, onFeedback } = {}) {
  if (!input || input.dataset.phoneBound) return;
  input.dataset.phoneBound = '1';
  input.setAttribute('inputmode', 'tel');
  const setErr = (msg) => {
    if (onFeedback) { onFeedback(msg); return; }
    const field = input.closest('.field');
    if (field) {
      field.classList.toggle('invalid', Boolean(msg));
      const err = field.querySelector('.field-error');
      if (err) err.textContent = msg || '';
    }
  };
  input.addEventListener('input', () => {
    const { value, truncated } = sanitizePhoneValue(input.value);
    if (input.value !== value) input.value = value;
    if (truncated) {
      setErr('Phone number must not exceed 12 digits.');
    } else {
      const msg = validatePhone(input.value, { required });
      setErr(input.value.trim() ? msg : null);
    }
  });
}

// ---------- modal ----------
export function initPasswordToggles(root = document) {
  root.querySelectorAll('.pw-wrap').forEach((wrap) => {
    const input = wrap.querySelector('input');
    const btn = wrap.querySelector('.pw-toggle');
    if (!input || !btn || btn.dataset.bound) return;
    btn.dataset.bound = '1';
    btn.innerHTML = icon('eye');
    btn.addEventListener('click', () => {
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      btn.innerHTML = icon(show ? 'eyeOff' : 'eye');
      btn.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
    });
  });
}

export function openModal(html, { onOpen } = {}) {
  const back = document.createElement('div');
  back.className = 'modal-back';
  back.innerHTML = `<div class="modal" role="dialog" aria-modal="true">${html}</div>`;
  const close = () => { back.remove(); document.removeEventListener('keydown', onKey); };
  const onKey = (e) => { if (e.key === 'Escape') close(); };
  document.addEventListener('keydown', onKey);
  back.addEventListener('mousedown', (e) => { if (e.target === back) close(); });
  back.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', close));
  document.body.appendChild(back);
  initPasswordToggles(back);
  const first = back.querySelector('input, select, textarea, button');
  if (first) first.focus();
  if (onOpen) onOpen(back, close);
  return { el: back, close };
}

export function confirmDialog({ title, message, confirmText = 'Confirm', danger = false }) {
  return new Promise((resolve) => {
    const m = openModal(`
      <h2>${esc(title)}</h2><p class="muted">${esc(message)}</p>
      <div class="modal-actions">
        <button class="btn" type="button" data-close>Cancel</button>
        <button class="btn ${danger ? 'btn-danger' : 'btn-primary'}" type="button" id="cf-ok">${esc(confirmText)}</button>
      </div>`);
    m.el.querySelector('#cf-ok').addEventListener('click', () => { m.close(); resolve(true); });
    m.el.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', () => resolve(false)));
    m.el.addEventListener('mousedown', (e) => { if (e.target === m.el) resolve(false); });
  });
}

// ---------- paging ----------
export function renderPager(el, data, onPage) {
  if (!data || data.totalItems === 0) { el.innerHTML = ''; return; }
  const from = data.page * data.size + 1;
  const to = Math.min((data.page + 1) * data.size, data.totalItems);
  el.innerHTML = `<div class="pager">
      <span class="muted small">Showing ${from}\u2013${to} of ${data.totalItems}</span>
      <div class="row">
        <button class="btn btn-sm" type="button" data-p="prev" ${data.page === 0 ? 'disabled' : ''}>Previous</button>
        <span class="small muted">Page ${data.page + 1} / ${Math.max(data.totalPages, 1)}</span>
        <button class="btn btn-sm" type="button" data-p="next" ${data.page + 1 >= data.totalPages ? 'disabled' : ''}>Next</button>
      </div></div>`;
  el.querySelector('[data-p="prev"]').addEventListener('click', () => onPage(data.page - 1));
  el.querySelector('[data-p="next"]').addEventListener('click', () => onPage(data.page + 1));
}

export function incidentRows(items, { detailBase, showReporter = false, showOfficer = false, showPriority = true, showAdminActions = false }) {
  return items.map((i) => `
    <tr>
      <td data-label="Reference"><a class="row-link mono" href="${detailBase}?id=${i.id}">${esc(i.reference)}</a></td>
      <td data-label="Category"><div>${esc(i.categoryName)}<span class="sub">${esc(i.location)}</span></div></td>
      ${showReporter ? `<td data-label="Reporter">${i.anonymous || i.reporterName === 'Anonymous' ? '<span class="badge">Anonymous</span>' : esc(i.reporterName)}</td>` : ''}
      ${showOfficer ? `<td data-label="Officer">${i.assignedOfficerName ? esc(i.assignedOfficerName) : '<span class="faint">Unassigned</span>'}</td>` : ''}
      ${showPriority ? `<td data-label="Priority">${priorityBadge(i.priority)}</td>` : ''}
      <td data-label="Status">${statusBadge(i.status)}</td>
      <td data-label="Reported">${fmtDateTime(i.createdAt)}</td>
      ${showAdminActions ? `<td data-label="Actions" class="right">${i.exportedAt
        ? `<button class="btn btn-sm btn-danger" type="button" data-del-inc="${i.id}" data-ref="${esc(i.reference)}" title="Exported ${esc(fmtDateTime(i.exportedAt))}">${icon('trash')}Delete</button>`
        : '<span class="faint small" title="Export to Excel (CSV) before deleting">Export first</span>'}</td>` : ''}
    </tr>`).join('');
}
