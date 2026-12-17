import { startPage } from '../page.js';
import { get, put } from '../api.js';
import { icon } from '../icons.js';
import {
  esc, fmtDate, toast, setLoading, clearErrors, showFieldErrors, alertBox, initials, initPasswordToggles,
  enforcePhoneInput, validatePhone
} from '../ui.js';

startPage({ title: 'My Profile', roles: ['USER', 'OFFICER', 'ADMIN'] }, async (user, root) => {
  const me = await get('/api/profile');
  root.innerHTML = `
    <div class="page-head"><div><h1>My profile</h1><p>Manage your contact details and password.</p></div></div>
    <div class="grid grid-2">
      <div class="card"><div class="row mb-2"><div class="avatar">${esc(initials(me.fullName))}</div>
          <div><strong>${esc(me.fullName)}</strong><div class="muted small">${icon('mail')} ${esc(me.email)}</div></div></div>
        <form id="p-form" class="stack" novalidate><div id="p-msg"></div>
          <div class="field"><label for="p-name">Full name <span class="req">*</span></label><input class="input" id="p-name" name="fullName" maxlength="100" value="${esc(me.fullName)}"><div class="field-error"></div></div>
          <div class="field"><label for="p-email">Email</label><input class="input" id="p-email" value="${esc(me.email)}" disabled><div class="help">Your email is your sign-in name and cannot be changed here.</div></div>
          <div class="field"><label for="p-phone">Phone</label><input class="input" id="p-phone" name="phone" maxlength="30" value="${esc(me.phone || '')}"><div class="field-error"></div></div>
          <div class="row wrap"><span class="badge role-${esc(me.role)}">${esc(me.roleLabel)}</span>${me.jobLabel ? `<span class="badge" style="background:var(--surface-3);color:var(--muted)">${esc(me.jobLabel)}</span>` : ''}<span class="muted small">Member since ${fmtDate(me.createdAt)}</span></div>
          <button class="btn btn-primary" type="submit">Save profile</button></form></div>
      <div class="card"><div class="card-head"><h2>Change password</h2></div>
        <form id="w-form" class="stack" novalidate><div id="w-msg"></div>
          <div class="field"><label for="w-cur">Current password</label><div class="pw-wrap"><input class="input" id="w-cur" name="currentPassword" type="password" autocomplete="current-password"><button class="icon-btn pw-toggle" type="button" aria-label="Show password"></button></div><div class="field-error"></div></div>
          <div class="field"><label for="w-new">New password</label><div class="pw-wrap"><input class="input" id="w-new" name="newPassword" type="password" autocomplete="new-password"><button class="icon-btn pw-toggle" type="button" aria-label="Show password"></button></div><div class="help">5-72 characters with uppercase, lowercase and a digit.</div><div class="field-error"></div></div>
          <div class="field"><label for="w-conf">Confirm new password</label><div class="pw-wrap"><input class="input" id="w-conf" name="confirmPassword" type="password" autocomplete="new-password"><button class="icon-btn pw-toggle" type="button" aria-label="Show password"></button></div><div class="field-error"></div></div>
          <button class="btn btn-primary" type="submit">Update password</button></form></div>
    </div>`;

  initPasswordToggles(root);

  const pf = root.querySelector('#p-form');
  enforcePhoneInput(pf.phone);
  pf.addEventListener('submit', async (e) => {
    e.preventDefault(); clearErrors(pf);
    root.querySelector('#p-msg').innerHTML = '';
    const phoneErr = validatePhone(pf.phone.value);
    if (phoneErr) { showFieldErrors(pf, { phone: phoneErr }); return; }
    const btn = pf.querySelector('button[type=submit]'); setLoading(btn, true);
    try { await put('/api/profile', { fullName: pf.fullName.value, phone: pf.phone.value }); toast('Profile saved.', 'success'); setTimeout(() => window.location.reload(), 600); }
    catch (err) { if (!showFieldErrors(pf, err.errors)) root.querySelector('#p-msg').innerHTML = alertBox('error', err.message); setLoading(btn, false); }
  });

  const wf = root.querySelector('#w-form');
  wf.addEventListener('submit', async (e) => {
    e.preventDefault(); clearErrors(wf);
    root.querySelector('#w-msg').innerHTML = '';
    if (wf.newPassword.value !== wf.confirmPassword.value) { showFieldErrors(wf, { confirmPassword: 'Passwords do not match.' }); return; }
    const btn = wf.querySelector('button[type=submit]'); setLoading(btn, true);
    try {
      await put('/api/profile/password', { currentPassword: wf.currentPassword.value, newPassword: wf.newPassword.value, confirmPassword: wf.confirmPassword.value });
      wf.reset(); toast('Password updated. Please sign in again.', 'success');
      setTimeout(() => { window.location.href = '/login.html?out=1'; }, 900);
    } catch (err) { if (!showFieldErrors(wf, err.errors)) root.querySelector('#w-msg').innerHTML = alertBox('error', err.message); }
    setLoading(btn, false);
  });
});
