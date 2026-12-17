// Application shell: authenticates the page, enforces role routing, builds sidebar + top bar.
import { get, logout } from './api.js';
import { icon, bduLogo } from './icons.js';
import { esc, initials, openModal } from './ui.js';

const IDLE_TIMEOUT_MS = 15 * 60 * 1000; // 15 minutes inactivity auto-logout
const IDLE_WARN_MS = 60 * 1000;         // warn 60 seconds before logout
const ACTIVITY_KEY = 'ucsirs_last_activity';

const NAV = {
  USER: [
    ['Dashboard', '/user/dashboard.html', 'dashboard'],
    ['Submit Incident', '/user/submit-incident.html', 'plus'],
    ['My Reports', '/user/my-reports.html', 'folder'],
    ['Campus Safety', '/safety.html', 'shield'],
    ['Notifications', '/notifications.html', 'bell', 'notif'],
    ['My Profile', '/profile.html', 'user']
  ],
  OFFICER: [
    ['Dashboard', '/officer/dashboard.html', 'dashboard'],
    ['Assigned Incidents', '/officer/assigned-incidents.html', 'list'],
    ['Shifts & Devices', '/officer/shifts.html', 'clock'],
    ['Campus Safety', '/safety.html', 'shield'],
    ['Notifications', '/notifications.html', 'bell', 'notif'],
    ['My Profile', '/profile.html', 'user']
  ],
  ADMIN: [
    ['Dashboard', '/admin/dashboard.html', 'dashboard'],
    ['Incident Management', '/admin/incidents.html', 'list'],
    ['User Management', '/admin/users.html', 'users'],
    ['Incident Categories', '/admin/categories.html', 'tag'],
    ['Campus Ops & Audit', '/admin/operations.html', 'chart'],
    ['Campus Safety', '/safety.html', 'shield'],
    ['Notifications', '/notifications.html', 'bell', 'notif'],
    ['My Profile', '/profile.html', 'user']
  ]
};

export const HOME = {
  USER: '/user/dashboard.html',
  OFFICER: '/officer/dashboard.html',
  ADMIN: '/admin/dashboard.html'
};

export const DETAIL = {
  USER: '/user/incident-details.html',
  OFFICER: '/officer/incident-details.html',
  ADMIN: '/admin/incident-details.html'
};

/**
 * @param {{title:string, roles:string[], active?:string}} opts
 * @returns the signed-in user, or never resolves when redirecting.
 */
export async function initPage({ title, roles, active }) {
  let user;
  try {
    user = await get('/api/auth/me');
  } catch (e) {
    if (e.status !== 401) document.body.innerHTML = '<p class="content">Unable to load the application. Please try again.</p>';
    return new Promise(() => {});
  }
  if (roles && !roles.includes(user.role)) {
    window.location.replace(HOME[user.role] || '/login.html');
    return new Promise(() => {});
  }

  document.title = title + ' \u00b7 BiT UCSIRS';
  const content = document.getElementById('content');
  const here = active || window.location.pathname;
  const links = NAV[user.role].map(([label, href, ic, tag]) => `
      <a href="${href}" class="${href === here ? 'active' : ''}" ${href === here ? 'aria-current="page"' : ''}>
        ${icon(ic)}<span>${esc(label)}</span>${tag ? '<span class="badge-count hidden" id="nav-notif">0</span>' : ''}
      </a>`).join('');

  const app = document.createElement('div');
  app.className = 'app';
  app.id = 'app';
  app.innerHTML = `
    <aside class="sidebar" id="sidebar" aria-label="Main navigation">
      <a class="brand" href="/">
        <div class="brand-mark brand-logo">${bduLogo()}</div>
        <div><div class="brand-name"><span class="bdu-tag">BiT</span> &middot; UCSIRS</div><div class="brand-sub">Bahir Dar Institute of Technology</div></div>
      </a>
      <nav class="nav"><div class="nav-label">${esc(roleLabel(user.role))}</div>${links}</nav>
      <div class="sidebar-foot">
        <div class="user-chip">
          <div class="avatar" aria-hidden="true">${esc(initials(user.fullName))}</div>
          <div class="who"><strong>${esc(user.fullName)}</strong><span>${esc(user.role === 'USER' && user.jobLabel ? user.jobLabel : user.roleLabel)}</span></div>
        </div>
        <button class="btn btn-ghost btn-block" id="logout-btn" type="button">${icon('logout')}Sign out</button>
      </div>
    </aside>
    <div class="scrim" id="scrim"></div>
    <div class="main">
      <header class="topbar">
        <button class="icon-btn menu-btn" id="menu-btn" type="button" aria-label="Open menu">${icon('menu')}</button>
        <h1>${esc(title)}</h1>
        <div class="spacer"></div>
        <a class="icon-btn" href="/notifications.html" aria-label="Notifications">${icon('bell')}<span class="dot hidden" id="top-notif">0</span></a>
      </header>
    </div>`;
  content.parentNode.insertBefore(app, content);
  const mainEl = app.querySelector('.main');
  mainEl.appendChild(content);
  const footer = document.createElement('footer');
  footer.className = 'app-footer';
  footer.innerHTML = `
    <div class="app-footer-inner small">
      <div><strong>Bahir Dar Institute of Technology (BiT)</strong> &middot; Campus Safety &amp; Incident Reporting System</div>
      <div class="row">
        <a href="/safety.html">Campus Safety</a>
        <a href="tel:0992741269">Emergency: 0992741269</a>
      </div>
    </div>`;
  mainEl.appendChild(footer);

  app.querySelector('#logout-btn').addEventListener('click', () => logout('out=1'));
  const toggle = () => app.classList.toggle('nav-open');
  app.querySelector('#menu-btn').addEventListener('click', toggle);
  app.querySelector('#scrim').addEventListener('click', toggle);

  const idleTracker = startIdleMonitor();
  refreshUnread();
  setInterval(() => {
    if (!idleTracker.isIdleOrWarning()) refreshUnread();
  }, 60000);
  return user;
}

function startIdleMonitor() {
  let lastActivity = Date.now();
  let lastWrite = 0;
  let warnModal = null;
  let loggingOut = false;

  const writeSharedActivity = (ts) => {
    if (ts - lastWrite < 1000) return;
    lastWrite = ts;
    try { localStorage.setItem(ACTIVITY_KEY, String(ts)); } catch (e) { /* ignore */ }
  };
  writeSharedActivity(lastActivity);

  const closeWarn = () => {
    if (warnModal) {
      warnModal.close();
      warnModal = null;
    }
  };

  const bump = () => {
    if (loggingOut || warnModal) return;
    lastActivity = Date.now();
    writeSharedActivity(lastActivity);
  };

  for (const ev of ['pointerdown', 'mousemove', 'keydown', 'scroll', 'touchstart']) {
    window.addEventListener(ev, bump, { passive: true });
  }
  window.addEventListener('storage', (e) => {
    if (e.key === ACTIVITY_KEY && e.newValue) {
      const ts = Number(e.newValue);
      if (Number.isFinite(ts) && ts > lastActivity) {
        lastActivity = ts;
        closeWarn();
      }
    }
  });

  const doAutoLogout = () => {
    if (loggingOut) return;
    loggingOut = true;
    clearInterval(timer);
    closeWarn();
    logout('idle=1');
  };

  const checkIdle = () => {
    if (loggingOut) return;
    const elapsed = Date.now() - lastActivity;
    if (elapsed >= IDLE_TIMEOUT_MS) {
      doAutoLogout();
      return;
    }
    const remaining = IDLE_TIMEOUT_MS - elapsed;
    if (remaining <= IDLE_WARN_MS) {
      const secs = Math.max(1, Math.ceil(remaining / 1000));
      if (!warnModal) {
        warnModal = openModal(`
          <h2>Session expiring due to inactivity</h2>
          <p class="muted">You have been inactive. You will be automatically signed out in <strong id="idle-sec">${secs}</strong> seconds.</p>
          <div class="modal-actions">
            <button class="btn" type="button" id="idle-out">Sign out now</button>
            <button class="btn btn-primary" type="button" id="idle-stay">Stay signed in</button>
          </div>`);
        warnModal.el.querySelector('#idle-stay').addEventListener('click', () => {
          closeWarn();
          lastActivity = Date.now();
          lastWrite = 0;
          writeSharedActivity(lastActivity);
          refreshUnread();
        });
        warnModal.el.querySelector('#idle-out').addEventListener('click', () => {
          loggingOut = true;
          clearInterval(timer);
          closeWarn();
          logout('out=1');
        });
      } else {
        const el = warnModal.el.querySelector('#idle-sec');
        if (el) el.textContent = String(secs);
      }
    }
  };

  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) checkIdle();
  });

  const timer = setInterval(checkIdle, 1000);
  return {
    isIdleOrWarning: () => loggingOut || warnModal !== null || (Date.now() - lastActivity) >= (IDLE_TIMEOUT_MS - IDLE_WARN_MS)
  };
}

export async function refreshUnread() {
  try {
    const { unread } = await get('/api/notifications/unread-count');
    for (const id of ['nav-notif', 'top-notif']) {
      const el = document.getElementById(id);
      if (!el) continue;
      el.textContent = unread > 99 ? '99+' : unread;
      el.classList.toggle('hidden', unread === 0);
    }
  } catch (e) { /* non-critical */ }
}

function roleLabel(role) {
  return { USER: 'BiT Reporter Portal', OFFICER: 'BiT Security Officer', ADMIN: 'BiT Administration' }[role] || '';
}
