import { request, get } from '../api.js';
import { HOME } from '../shell.js';
import { icon } from '../icons.js';
import { alertBox, setLoading, initPasswordToggles, enforcePhoneInput, validatePhone } from '../ui.js';

const PASSWORD_RULE = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{5,72}$/;

const form = document.getElementById('register-form');
const msg = document.getElementById('msg');

document.querySelectorAll('[data-icon]').forEach((el) => {
  el.innerHTML = icon(el.dataset.icon);
});
initPasswordToggles(document);
enforcePhoneInput(form.phone, {
  onFeedback: (msgText) => {
    const el = document.getElementById('err-phone');
    if (el) el.textContent = msgText || '';
    form.phone.closest('.field')?.classList.toggle('invalid', Boolean(msgText));
  }
});

// Already signed in? Go straight to the role dashboard.
get('/api/auth/me')
  .then((u) => window.location.replace(HOME[u.role] || '/login.html'))
  .catch(() => {});

function fieldError(name, message) {
  const el = document.getElementById('err-' + name);
  if (el) el.textContent = message;
  const input = form.querySelector(`[name="${CSS.escape(name)}"]`);
  if (input) input.closest('.field')?.classList.add('invalid');
}

function clearErrors() {
  form.querySelectorAll('.field').forEach((f) => f.classList.remove('invalid'));
  form.querySelectorAll('.field-error').forEach((e) => { e.textContent = ''; });
}

form.addEventListener('submit', async (e) => {
  e.preventDefault();
  clearErrors();
  msg.innerHTML = '';

  const fullName = form.fullName.value.trim();
  const email = form.email.value.trim();
  const job = form.job.value;
  const phone = form.phone.value.trim();
  const password = form.password.value;
  const confirmPassword = form.confirmPassword.value;

  let hasError = false;

  if (fullName && (fullName.length < 2 || fullName.length > 100)) {
    fieldError('fullName', 'Full name must be 2-100 characters.');
    hasError = true;
  }
  if (!email) {
    fieldError('email', 'Email address is required.');
    hasError = true;
  } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    fieldError('email', 'Enter a valid email address.');
    hasError = true;
  }
  if (!job) {
    fieldError('job', 'Please select your position at BiT.');
    hasError = true;
  }
  const phoneErr = validatePhone(phone);
  if (phoneErr) {
    fieldError('phone', phoneErr);
    hasError = true;
  }
  if (!password) {
    fieldError('password', 'Password is required.');
    hasError = true;
  } else if (!PASSWORD_RULE.test(password)) {
    fieldError('password', 'Password must be 5-72 characters and include an uppercase letter, a lowercase letter, and a digit.');
    hasError = true;
  }
  if (!confirmPassword) {
    fieldError('confirmPassword', 'Please confirm your password.');
    hasError = true;
  } else if (password !== confirmPassword) {
    fieldError('confirmPassword', 'Passwords do not match.');
    hasError = true;
  }
  if (hasError) return;

  const btn = form.querySelector('button[type=submit]');
  setLoading(btn, true);

  try {
    await request('/api/auth/register', {
      method: 'POST',
      json: {
        fullName: fullName || null,
        email,
        job,
        phone: phone || null,
        password,
        confirmPassword
      }
    });
    window.location.href = '/login.html?registered=1';
  } catch (err) {
    if (err.errors) {
      let any = false;
      Object.entries(err.errors).forEach(([name, message]) => {
        fieldError(name, message);
        any = true;
      });
      if (!any) msg.innerHTML = alertBox('error', err.message);
    } else {
      msg.innerHTML = alertBox('error', err.message);
    }
    setLoading(btn, false);
  }
});
