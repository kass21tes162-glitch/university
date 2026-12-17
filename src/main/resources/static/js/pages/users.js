import { startPage } from '../page.js';
import { get, post, put, patch, query } from '../api.js';
import { icon } from '../icons.js';
import {
  esc, fmtDate, toast, debounce, skeletonRows, emptyState, errorState, renderPager, openModal, confirmDialog,
  setLoading, clearErrors, showFieldErrors, enforcePhoneInput, validatePhone
} from '../ui.js';

const JOB_LABELS = {
  STUDENT: 'Student',
  LECTURER: 'Lecturer',
  OTHER: 'Other'
};

startPage({ title: 'User Management', roles: ['ADMIN'] }, async (me, root) => {
  const state = { page: 0, size: 10 };
  root.innerHTML = `
    <div class="page-head"><div><h1>User management</h1><p>Create reporter, officer, and admin accounts, manage roles, and activate or deactivate users.</p></div>
      <button class="btn btn-primary" id="add-user" type="button">${icon('plus')}Create user account</button></div>
    <div class="card mb-2"><form id="filters" class="filters" role="search">
      <div class="field wide"><label for="u-q">Search</label><input class="input" id="u-q" name="q" type="search" placeholder="Name or email" maxlength="100"></div>
      <div class="field"><label for="u-role">Role</label><select id="u-role" name="role"><option value="">All roles</option><option value="USER">User (Reporter)</option><option value="OFFICER">Security Officer</option><option value="ADMIN">Administrator</option></select></div>
      <div class="field"><label for="u-status">Status</label><select id="u-status" name="status"><option value="">All</option><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option></select></div>
      <div><button class="btn" type="button" id="u-reset">Reset</button></div>
    </form></div>
    <div id="area"></div><div id="pager"></div>`;
  const form = root.querySelector('#filters');
  const area = root.querySelector('#area');
  const pager = root.querySelector('#pager');

  async function load() {
    area.innerHTML = skeletonRows(6);
    try {
      const f = Object.fromEntries(new FormData(form));
      const data = await get('/api/admin/users' + query({ q: (f.q || '').trim(), role: f.role, status: f.status, page: state.page, size: state.size }));
      if (!data.items.length) {
        area.innerHTML = `<div class="card">${emptyState('No users found', 'Change the filters or create a new account.', 'users')}</div>`;
        pager.innerHTML = '';
        return;
      }
      area.innerHTML = `<div class="table-wrap"><table class="table-stack"><thead><tr><th>Name</th><th>Position</th><th>Role</th><th>Status</th><th>Joined</th><th class="right">Actions</th></tr></thead><tbody>
        ${data.items.map((u) => `<tr>
          <td data-label="Name"><div><strong>${esc(u.fullName)}</strong><span class="sub">${esc(u.email)}${u.phone ? ' &middot; ' + esc(u.phone) : ''}</span></div></td>
          <td data-label="Position">${u.job ? `<span class="badge" style="background:var(--surface-3);color:var(--muted)">${esc(u.jobLabel || JOB_LABELS[u.job] || u.job)}</span>` : '<span class="faint">&mdash;</span>'}</td>
          <td data-label="Role"><span class="badge role-${esc(u.role)}">${esc(u.roleLabel)}</span></td>
          <td data-label="Status"><span class="badge acc-${esc(u.accountStatus)}">${u.accountStatus === 'ACTIVE' ? 'Active' : 'Inactive'}</span></td>
          <td data-label="Joined">${fmtDate(u.createdAt)}</td>
          <td data-label="Actions" class="right"><div class="row end wrap">
            <button class="btn btn-sm" type="button" data-edit="${u.id}">${icon('edit')}Edit</button>
            <button class="btn btn-sm" type="button" data-pw="${u.id}" data-name="${esc(u.fullName)}">${icon('key')}Password</button>
            ${u.accountStatus === 'ACTIVE' ? `<button class="btn btn-sm" type="button" data-reset-email="${u.id}" data-name="${esc(u.fullName)}" title="Send password reset email">${icon('mail')}Reset email</button>` : ''}
            ${u.id === me.id ? '' : `<button class="btn btn-sm ${u.accountStatus === 'ACTIVE' ? 'btn-danger' : 'btn-success'}" type="button" data-toggle="${u.id}" data-active="${u.accountStatus === 'ACTIVE'}" data-name="${esc(u.fullName)}">${u.accountStatus === 'ACTIVE' ? 'Deactivate' : 'Activate'}</button>`}
          </div></td></tr>`).join('')}</tbody></table></div>`;
      const byId = Object.fromEntries(data.items.map((u) => [u.id, u]));
      area.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => editDialog(byId[b.dataset.edit])));
      area.querySelectorAll('[data-pw]').forEach((b) => b.addEventListener('click', () => passwordDialog(b.dataset.pw, b.dataset.name)));
      area.querySelectorAll('[data-reset-email]').forEach((b) => b.addEventListener('click', () => sendResetEmail(b.dataset.resetEmail, b.dataset.name)));
      area.querySelectorAll('[data-toggle]').forEach((b) => b.addEventListener('click', () => toggleStatus(b)));
      renderPager(pager, data, (p) => { state.page = p; load(); });
    } catch (e) {
      area.innerHTML = `<div class="card">${errorState(e.message)}</div>`;
      area.querySelector('#retry').addEventListener('click', load);
    }
  }

  async function sendResetEmail(id, name) {
    const ok = await confirmDialog({
      title: 'Send password reset email',
      message: `Issue a password reset code and email it to ${name}?`,
      confirmText: 'Send email'
    });
    if (!ok) return;
    try {
      const res = await post(`/api/admin/users/${id}/password-reset-email`, {});
      toast(res.message || 'Password reset request processed.', res.emailSent ? 'success' : 'info');
    } catch (e) { toast(e.message, 'error'); }
  }

  async function toggleStatus(b) {
    const activate = b.dataset.active !== 'true';
    const ok = await confirmDialog({
      title: activate ? 'Activate account' : 'Deactivate account',
      message: activate ? `${b.dataset.name} will be able to sign in again.` : `${b.dataset.name} will be signed out and unable to sign in until reactivated.`,
      confirmText: activate ? 'Activate' : 'Deactivate',
      danger: !activate
    });
    if (!ok) return;
    try {
      await patch(`/api/admin/users/${b.dataset.toggle}/status`, { status: activate ? 'ACTIVE' : 'INACTIVE' });
      toast('Account ' + (activate ? 'activated' : 'deactivated') + '.', 'success');
      load();
    } catch (e) { toast(e.message, 'error'); }
  }

  function createDialog() {
    const m = openModal(`<h2>Create user account</h2>
      <form id="u-form" class="stack" novalidate><div id="u-msg"></div>
        <div class="field"><label for="n-name">Full name <span class="req">*</span></label><input class="input" id="n-name" name="fullName" maxlength="100"><div class="field-error"></div></div>
        <div class="field"><label for="n-email">Email <span class="req">*</span></label><input class="input" id="n-email" name="email" type="email" maxlength="150" placeholder="e.g. abebe@gmail.com"><div class="field-error"></div></div>
        <div class="form-grid">
          <div class="field"><label for="n-role">System Role <span class="req">*</span></label>
            <select id="n-role" name="role">
              <option value="USER">User (Reporter)</option>
              <option value="OFFICER">Security Officer</option>
              <option value="ADMIN">Administrator</option>
            </select><div class="field-error"></div></div>
          <div class="field"><label for="n-job">Position at BiT</label>
            <select id="n-job" name="job">
              <option value="STUDENT">Student</option>
              <option value="LECTURER">Lecturer</option>
              <option value="OTHER">Other</option>
            </select><div class="field-error"></div></div>
        </div>
        <div class="field"><label for="n-phone">Phone</label><input class="input" id="n-phone" name="phone" maxlength="30" placeholder="e.g. +251 911 000 000"><div class="field-error"></div></div>
        <div class="field"><label for="n-pw">Temporary password <span class="req">*</span></label><div class="pw-wrap"><input class="input" id="n-pw" name="password" type="password" autocomplete="new-password"><button class="icon-btn pw-toggle" type="button" aria-label="Show password"></button></div><div class="help">5-72 characters with uppercase, lowercase and a digit.</div><div class="field-error"></div></div>
        <div class="modal-actions"><button class="btn" type="button" data-close>Cancel</button><button class="btn btn-primary" type="submit">Create account</button></div>
      </form>`);
    const f = m.el.querySelector('#u-form');
    enforcePhoneInput(f.phone);
    f.role.addEventListener('change', () => {
      if (f.role.value !== 'USER' && f.job.value === 'STUDENT') f.job.value = 'OTHER';
    });
    f.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearErrors(f);
      const phoneErr = validatePhone(f.phone.value);
      if (phoneErr) { showFieldErrors(f, { phone: phoneErr }); return; }
      const payload = {
        fullName: f.fullName.value.trim(),
        email: f.email.value.trim(),
        role: f.role.value,
        job: f.job.value || null,
        phone: f.phone.value.trim() || null,
        password: f.password.value
      };
      const btn = f.querySelector('button[type=submit]');
      setLoading(btn, true);
      try {
        await post('/api/admin/users', payload);
        m.close();
        toast('Account created.', 'success');
        load();
      } catch (err) {
        if (!showFieldErrors(f, err.errors)) {
          m.el.querySelector('#u-msg').innerHTML = `<div class="alert alert-error">${esc(err.message)}</div>`;
        }
        setLoading(btn, false);
      }
    });
  }

  function editDialog(u) {
    const staffRole = u.role !== 'USER';
    const m = openModal(`<h2>Edit ${esc(u.fullName)}</h2>
      <form id="e-form" class="stack" novalidate><div id="e-msg"></div>
        <div class="field"><label for="e-name">Full name <span class="req">*</span></label><input class="input" id="e-name" name="fullName" maxlength="100" value="${esc(u.fullName)}"><div class="field-error"></div></div>
        <div class="field"><label>Email</label><input class="input" value="${esc(u.email)}" disabled></div>
        <div class="form-grid">
          <div class="field"><label for="e-role">Role</label>
            <select id="e-role" name="role" ${staffRole && u.id !== me.id ? '' : 'disabled'}>
              ${u.role === 'USER'
                ? '<option value="USER" selected>User (Reporter)</option>'
                : `<option value="OFFICER" ${u.role === 'OFFICER' ? 'selected' : ''}>Security Officer</option><option value="ADMIN" ${u.role === 'ADMIN' ? 'selected' : ''}>Administrator</option>`}
            </select><div class="field-error"></div></div>
          <div class="field"><label for="e-phone">Phone</label><input class="input" id="e-phone" name="phone" maxlength="30" value="${esc(u.phone || '')}"><div class="field-error"></div></div>
        </div>
        <div class="modal-actions"><button class="btn" type="button" data-close>Cancel</button><button class="btn btn-primary" type="submit">Save changes</button></div>
      </form>`);
    const f = m.el.querySelector('#e-form');
    enforcePhoneInput(f.phone);
    f.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearErrors(f);
      const phoneErr = validatePhone(f.phone.value);
      if (phoneErr) { showFieldErrors(f, { phone: phoneErr }); return; }
      const btn = f.querySelector('button[type=submit]');
      setLoading(btn, true);
      try {
        await put('/api/admin/users/' + u.id, {
          fullName: f.fullName.value.trim(),
          phone: f.phone.value.trim() || null,
          role: f.role.value
        });
        m.close();
        toast('User updated.', 'success');
        load();
      } catch (err) {
        if (!showFieldErrors(f, err.errors)) {
          m.el.querySelector('#e-msg').innerHTML = `<div class="alert alert-error">${esc(err.message)}</div>`;
        }
        setLoading(btn, false);
      }
    });
  }

  function passwordDialog(id, name) {
    const m = openModal(`<h2>Reset password</h2><p class="muted">Set a new temporary password for ${esc(name)}.</p>
      <form id="p-form" class="stack" novalidate><div id="p-msg"></div>
        <div class="field"><label for="p-pw">New password</label><div class="pw-wrap"><input class="input" id="p-pw" name="newPassword" type="password" autocomplete="new-password"><button class="icon-btn pw-toggle" type="button" aria-label="Show password"></button></div><div class="help">5-72 characters with uppercase, lowercase and a digit.</div><div class="field-error"></div></div>
        <div class="modal-actions"><button class="btn" type="button" data-close>Cancel</button><button class="btn btn-primary" type="submit">Reset password</button></div>
      </form>`);
    const f = m.el.querySelector('#p-form');
    f.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearErrors(f);
      const btn = f.querySelector('button[type=submit]');
      setLoading(btn, true);
      try {
        await put(`/api/admin/users/${id}/password`, { newPassword: f.newPassword.value });
        m.close();
        toast('Password reset.', 'success');
      } catch (err) {
        if (!showFieldErrors(f, err.errors)) {
          m.el.querySelector('#p-msg').innerHTML = `<div class="alert alert-error">${esc(err.message)}</div>`;
        }
        setLoading(btn, false);
      }
    });
  }

  root.querySelector('#add-user').addEventListener('click', createDialog);
  form.addEventListener('submit', (e) => e.preventDefault());
  form.q.addEventListener('input', debounce(() => { state.page = 0; load(); }));
  form.querySelectorAll('select').forEach((s) => s.addEventListener('change', () => { state.page = 0; load(); }));
  root.querySelector('#u-reset').addEventListener('click', () => { form.reset(); state.page = 0; load(); });
  await load();
});
