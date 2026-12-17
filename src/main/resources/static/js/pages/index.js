import { get } from '../api.js';
import { HOME } from '../shell.js';
import { icon } from '../icons.js';
import { esc, fmtDateTime, openModal } from '../ui.js';

document.querySelectorAll('[data-icon]').forEach((el) => {
  el.innerHTML = icon(el.dataset.icon);
});

const SEVERITY_ORDER = { URGENT: 0, WARNING: 1, INFO: 2 };
const SEVERITY_LABEL = { URGENT: 'Urgent Emergency', WARNING: 'Warning', INFO: 'Announcement' };

function sanitizeTel(phone) {
  return String(phone || '').replace(/[^+\d]/g, '');
}

async function loadAnnouncements() {
  const host = document.getElementById('public-announcements');
  if (!host) return;
  try {
    const items = await get('/api/announcements');
    if (!items || !items.length) {
      host.innerHTML = `<div class="card full"><p class="muted mb-0">No active public safety announcements at this time.</p></div>`;
      return;
    }
    const sorted = [...items].sort((a, b) => (SEVERITY_ORDER[a.severity] ?? 9) - (SEVERITY_ORDER[b.severity] ?? 9));
    host.innerHTML = sorted.map((a, idx) => {
      const sev = a.severity || 'INFO';
      const cardCls = sev === 'URGENT' ? 'ann-urgent' : (sev === 'WARNING' ? 'ann-warning' : 'ann-info');
      return `
        <article class="card ann-card ${cardCls}">
          <div class="row between wrap">
            <span class="badge ann-${esc(sev)}">${sev === 'URGENT' ? icon('alert') : icon('bell')}${esc(SEVERITY_LABEL[sev] || sev)}</span>
            <span class="small faint">${fmtDateTime(a.createdAt)}</span>
          </div>
          <h3>${esc(a.title)}</h3>
          <p class="ann-excerpt">${esc(a.message)}</p>
          <div class="row between wrap mt-1">
            <span class="small muted">${a.campusLocationName ? esc(a.campusLocationName) : 'All BiT Campus'}</span>
            <button class="btn btn-sm" type="button" data-ann-idx="${idx}">View details</button>
          </div>
        </article>`;
    }).join('');

    host.querySelectorAll('[data-ann-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const a = sorted[Number(btn.dataset.annIdx)];
        if (!a) return;
        const sev = a.severity || 'INFO';
        openModal(`
          <div class="row between wrap mb-1">
            <span class="badge ann-${esc(sev)}">${esc(SEVERITY_LABEL[sev] || sev)}</span>
            <span class="small muted">Published ${fmtDateTime(a.createdAt)}</span>
          </div>
          <h2>${esc(a.title)}</h2>
          <p class="small muted mb-2">
            Scope: <strong>${esc(a.campusLocationName || 'All BiT Campus')}</strong>
            ${a.publishedByName ? ` &middot; By ${esc(a.publishedByName)}` : ''}
            ${a.expiresAt ? ` &middot; Valid until ${fmtDateTime(a.expiresAt)}` : ''}
          </p>
          <div class="desc" style="background:#f8fafc;color:#0f172a;border-color:#e2e8f0;">${esc(a.message)}</div>
          <div class="modal-actions">
            <button class="btn btn-primary" type="button" data-close>Close</button>
          </div>`);
      });
    });
  } catch (e) {
    host.innerHTML = `<div class="card full"><p class="muted mb-0">Unable to load announcements right now.</p></div>`;
  }
}

async function loadEmergencyContacts() {
  const host = document.getElementById('public-contacts');
  if (!host) return;
  try {
    const contacts = await get('/api/emergency-contacts');
    if (!contacts || !contacts.length) {
      host.innerHTML = `<div class="card full"><p class="muted mb-0">No public emergency contacts are configured right now.</p></div>`;
      return;
    }
    host.innerHTML = contacts.map((c) => {
      const tel = sanitizeTel(c.phone);
      const altTel = sanitizeTel(c.alternatePhone);
      return `
        <article class="card ec-card">
          <div class="row between wrap">
            <span class="badge st-SUBMITTED">${esc(c.department)}</span>
            <span class="small faint">${esc(c.availableHours || '24/7')}</span>
          </div>
          <h3>${esc(c.name)}</h3>
          <div class="ec-phone">${esc(c.phone)}</div>
          ${c.alternatePhone ? `<div class="small muted">Alt: <span class="mono">${esc(c.alternatePhone)}</span></div>` : ''}
          ${c.email ? `<div class="small muted">Email: <a href="mailto:${esc(c.email)}">${esc(c.email)}</a></div>` : ''}
          <div class="ec-actions">
            ${tel ? `<a class="btn btn-primary btn-sm" href="tel:${esc(tel)}">${icon('phone')}Call now</a>` : ''}
            ${altTel ? `<a class="btn btn-sm" href="tel:${esc(altTel)}">${icon('phone')}Alt line</a>` : ''}
          </div>
        </article>`;
    }).join('');
  } catch (e) {
    host.innerHTML = `<div class="card full"><p class="muted mb-0">Unable to load emergency contacts right now.</p></div>`;
  }
}

(async () => {
  loadAnnouncements();
  loadEmergencyContacts();
  try {
    const user = await get('/api/auth/me');
    const target = HOME[user.role] || '/login.html';
    const navActions = document.getElementById('nav-actions');
    const heroActions = document.getElementById('hero-actions');
    if (navActions) {
      navActions.innerHTML = `
        <span class="small muted hide-sm">${esc(user.fullName)}</span>
        <a class="btn btn-primary" href="${target}">${icon('dashboard')}Open Dashboard</a>`;
    }
    if (heroActions) {
      heroActions.innerHTML = `
        <a class="btn btn-primary" href="${target}">${icon('dashboard')}Go to ${esc(user.roleLabel)} Dashboard</a>
        ${user.role === 'USER' ? `<a class="btn" href="/user/submit-incident.html">${icon('plus')}Report an Incident</a>` : ''}`;
    }
  } catch (e) {
    // Public visitor: keep default Sign in / Anonymous Report actions visible.
  }
})();
