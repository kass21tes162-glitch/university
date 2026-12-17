import { initPage, HOME } from '../shell.js';
import { get, request } from '../api.js';
import { icon, bduLogo } from '../icons.js';
import { esc, fmtDateTime, toast, setLoading, clearErrors, showFieldErrors, alertBox, formatBytes } from '../ui.js';
import { detectAccuratePosition, formatAccuracy, parseGoogleMapsCoords } from '../geo.js';

const MAX_FILES = 3;
const MAX_BYTES = 5 * 1024 * 1024;
const BIT_AREAS_FALLBACK = [
  { name: 'BiT Main Library (Engineering Library)', latitude: 11.5975, longitude: 37.3955 },
  { name: 'BiT Main Gate & Guard Post', latitude: 11.5960, longitude: 37.3942 },
  { name: 'Academic & Lecture Blocks', latitude: 11.5980, longitude: 37.3962 },
  { name: 'Engineering Labs & Workshops', latitude: 11.5985, longitude: 37.3970 },
  { name: 'ICT & Computer Center', latitude: 11.5978, longitude: 37.3958 },
  { name: 'Student Dormitories', latitude: 11.5992, longitude: 37.3948 },
  { name: 'Student Cafeteria & Lounge', latitude: 11.5988, longitude: 37.3952 },
  { name: 'Administration & Registrar Building', latitude: 11.5970, longitude: 37.3950 },
  { name: 'Sports Field & Campus Grounds', latitude: 11.5998, longitude: 37.3965 }
];

async function resolveOptionalUser() {
  try {
    const res = await fetch('/api/auth/me', { credentials: 'same-origin', headers: { Accept: 'application/json' } });
    if (!res.ok) return null;
    return await res.json();
  } catch (e) {
    return null;
  }
}

function mountPublicShell() {
  document.title = 'Anonymous Incident Report \u00b7 BiT UCSIRS';
  const content = document.getElementById('content');
  const shell = document.createElement('div');
  shell.className = 'public-shell';
  shell.innerHTML = `
    <header class="public-header">
      <div class="public-wrap public-header-inner">
        <a class="brand home-brand" href="/">
          <div class="brand-mark brand-logo">${bduLogo()}</div>
          <div>
            <div class="brand-name"><span class="bdu-tag">BiT</span> &middot; UCSIRS</div>
            <div class="brand-sub">Bahir Dar Institute of Technology &middot; Anonymous Reporting</div>
          </div>
        </a>
        <div class="row">
          <a class="btn btn-sm" href="/">Home</a>
          <a class="btn btn-primary btn-sm" href="/login.html">Sign in</a>
        </div>
      </div>
    </header>`;
  content.parentNode.insertBefore(shell, content);
  shell.appendChild(content);
  const footer = document.createElement('footer');
  footer.className = 'app-footer';
  footer.innerHTML = `
    <div class="public-wrap app-footer-inner">
      <div class="small"><strong>Bahir Dar Institute of Technology (BiT)</strong> &middot; Campus Safety &amp; Incident Reporting System</div>
      <div class="row small">
        <a href="/">Home</a>
        <a href="/login.html">Sign in</a>
        <a href="tel:0992741269">Emergency: 0992741269</a>
      </div>
    </div>`;
  shell.appendChild(footer);
  return document.getElementById('page');
}

(async () => {
  const existingUser = await resolveOptionalUser();
  if (existingUser && existingUser.role !== 'USER') {
    window.location.replace(HOME[existingUser.role] || '/login.html');
    return;
  }

  let user = null;
  let root;
  if (existingUser) {
    user = await initPage({ title: 'Submit Incident', roles: ['USER'] });
    root = document.getElementById('page');
  } else {
    root = mountPublicShell();
  }
  const isLoggedIn = Boolean(user);

  let categories = [];
  let campusAreas = BIT_AREAS_FALLBACK;
  try {
    const [cats, locs] = await Promise.all([
      get('/api/categories'),
      get('/api/campus-locations').catch(() => [])
    ]);
    categories = cats;
    if (Array.isArray(locs) && locs.length) campusAreas = locs;
  } catch (e) { root.innerHTML = alertBox('error', e.message); return; }

  const pad = (n) => String(n).padStart(2, '0');
  const now = new Date();
  const nowLocal = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}T${pad(now.getHours())}:${pad(now.getMinutes())}`;

  root.innerHTML = `
    <div class="page-head">
      <div>
        <h1>${isLoggedIn ? 'Report an incident' : 'Submit an anonymous incident report'}</h1>
        <p>${isLoggedIn
          ? 'Provide as much accurate detail as you can. Fields marked * are required.'
          : 'No account or login required. Your identity will not be recorded or exposed.'}</p>
      </div>
      ${!isLoggedIn ? `<a class="btn btn-sm" href="/login.html">Have an account? Sign in</a>` : ''}
    </div>
    ${!isLoggedIn ? `<div class="alert alert-info mb-2" role="note">${icon('shield')}<span><strong>Anonymous Reporting:</strong> You are reporting without signing in. Campus safety officers and administrators will review this report without seeing any reporter identity.</span></div>` : ''}
    <div class="alert alert-warn mb-2" role="note">${icon('alert')}<span><strong>Emergency?</strong> UCSIRS is not an emergency service. Call campus security (<a href="tel:0992741269">0992741269</a>) or emergency services first, then file this report.</span></div>
    <div class="card"><form id="inc-form" class="stack" novalidate>
      <div id="form-msg"></div>
      <div class="form-grid">
        <div class="field"><label for="categoryId">Category <span class="req">*</span></label>
          <select id="categoryId" name="categoryId"><option value="">Select a category...</option>
            ${categories.map((c) => `<option value="${c.id}">${esc(c.name)}</option>`).join('')}</select>
          <div class="field-error"></div></div>
        <div class="field"><label for="incidentDatetime">Date and time of the incident <span class="req">*</span></label>
          <input class="input" id="incidentDatetime" name="incidentDatetime" type="datetime-local" max="${nowLocal}" value="${nowLocal}">
          <div class="field-error"></div></div>
        <div class="field"><label for="bit-area">BiT Campus Building / Area (optional quick pick)</label>
          <select id="bit-area">
            <option value="">Choose a BiT building / area...</option>
            ${campusAreas.map((a) => `<option value="${esc(a.name)}" data-lat="${a.latitude ?? ''}" data-lng="${a.longitude ?? ''}">${esc(a.name)}</option>`).join('')}
            <option value="__other__">Other BiT campus location</option>
          </select></div>
        <div class="field"><label for="location">BiT Campus Location <span class="req">*</span></label>
          <input class="input" id="location" name="location" maxlength="200" placeholder="e.g. BiT Campus, Engineering Library 2nd floor / Block 12">
          <div class="field-error"></div></div>
        <div class="field full">
          <label for="maps-link">Google Maps Location <span class="muted small">(optional)</span></label>
          <div class="row wrap mb-1">
            <button class="btn btn-sm" id="gps-btn" type="button">${icon('pin')}Use my current GPS location</button>
            <a class="btn btn-sm btn-ghost" href="https://www.google.com/maps/@11.5975,37.3955,17z" target="_blank" rel="noopener noreferrer">${icon('pin')}Pick exact pin on Google Maps</a>
            <button class="btn btn-sm btn-ghost hidden" id="gps-clear" type="button">Clear Google Maps pin</button>
            <span class="small muted" id="gps-status">Optional — attach exact coordinates or paste a Google Maps link.</span>
          </div>
          <input class="input" id="maps-link" type="text" placeholder="Optional: paste Google Maps URL or coordinates (e.g. 11.5975, 37.3955)">
          <div class="mt-1 hidden" id="gps-preview"></div>
        </div>
        <div class="field full"><label for="description">Description <span class="req">*</span></label>
          <textarea class="input" id="description" name="description" maxlength="5000" rows="6" placeholder="What happened? Who or what was involved? Is anyone in danger?"></textarea>
          <div class="row between"><div class="field-error"></div><span class="help" id="desc-count">0 / 5000</span></div></div>
        ${isLoggedIn ? `
        <div class="field full">
          <label class="check" for="anonymous">
            <input type="checkbox" id="anonymous" name="anonymous">
            <span><strong>Submit anonymously</strong> &mdash; hide my identity and do not link this report to my account</span>
          </label>
        </div>` : ''}
        <div class="field full">
          <label class="check" for="urgent">
            <input type="checkbox" id="urgent" name="urgent">
            <span><strong>Urgent / Emergency</strong> &mdash; immediately send SMS &amp; email alerts to administrators and the assigned security officer</span>
          </label>
        </div>
        <div class="field full"><label>Supporting images (optional)</label>
          <div class="dropzone" id="dropzone" tabindex="0" role="button" aria-label="Choose images to upload">
            ${icon('upload')}<div><strong>Click to choose</strong> or drag images here</div>
            <div class="help">Up to ${MAX_FILES} images &middot; JPG or PNG &middot; max 5 MB each</div></div>
          <input id="images" type="file" accept="image/jpeg,image/png" multiple class="hidden">
          <div class="previews" id="previews"></div>
          <div class="field-error" id="img-error"></div></div>
      </div>
      <div class="row"><button class="btn btn-primary" type="submit">${icon('check')}${isLoggedIn ? 'Submit report' : 'Submit anonymous report'}</button>
        <a class="btn btn-ghost" href="${isLoggedIn ? '/user/dashboard.html' : '/'}">Cancel</a></div>
    </form></div>`;

  const form = root.querySelector('#inc-form');
  const input = root.querySelector('#images');
  const drop = root.querySelector('#dropzone');
  const previews = root.querySelector('#previews');
  const imgError = root.querySelector('#img-error');
  const bitArea = root.querySelector('#bit-area');
  const gpsBtn = root.querySelector('#gps-btn');
  const gpsClear = root.querySelector('#gps-clear');
  const gpsStatus = root.querySelector('#gps-status');
  const gpsPreview = root.querySelector('#gps-preview');
  const mapsLink = root.querySelector('#maps-link');
  let coords = null;
  let coordsSource = null; // 'manual' | 'gps' | 'zone'
  let lastArea = '';
  let files = [];
  const urls = [];

  function setCoords(lat, lng, label, source = 'manual') {
    coords = { lat: Number(lat.toFixed(6)), lng: Number(lng.toFixed(6)) };
    coordsSource = source;
    const url = `https://www.google.com/maps?q=${encodeURIComponent(coords.lat + ',' + coords.lng)}`;
    gpsPreview.innerHTML = `<a class="btn btn-sm" href="${url}" target="_blank" rel="noopener noreferrer">${icon('pin')}Open pin on Google Maps (${coords.lat.toFixed(5)}, ${coords.lng.toFixed(5)})</a>`;
    gpsPreview.classList.remove('hidden');
    gpsClear.classList.remove('hidden');
    gpsStatus.textContent = label || 'Google Maps location attached.';
    if (!form.location.value.trim()) {
      form.location.value = `BiT Campus (Google Maps: ${coords.lat.toFixed(5)}, ${coords.lng.toFixed(5)})`;
    }
  }

  function clearCoords() {
    coords = null;
    coordsSource = null;
    mapsLink.value = '';
    gpsPreview.innerHTML = '';
    gpsPreview.classList.add('hidden');
    gpsClear.classList.add('hidden');
    gpsStatus.textContent = 'Optional — attach exact coordinates or paste a Google Maps link.';
  }

  bitArea.addEventListener('change', () => {
    const opt = bitArea.selectedOptions[0];
    const val = bitArea.value;
    if (!val || val === '__other__') {
      if (form.location.value.trim() === lastArea) form.location.value = '';
      lastArea = '';
      form.location.focus();
      return;
    }
    const cur = form.location.value.trim();
    if (!cur || cur === lastArea || cur.startsWith('BiT Campus (Google Maps:')) {
      form.location.value = val;
    }
    if ((!coords || coordsSource === 'zone' || coordsSource === 'gps-coarse') && opt && opt.dataset.lat && opt.dataset.lng) {
      const lat = Number(opt.dataset.lat);
      const lng = Number(opt.dataset.lng);
      mapsLink.value = `${lat.toFixed(6)}, ${lng.toFixed(6)}`;
      setCoords(lat, lng, `BiT zone coordinates attached (${val}).`, 'zone');
    }
    lastArea = val;
  });

  gpsBtn.addEventListener('click', async () => {
    if (!navigator.geolocation) {
      gpsStatus.textContent = 'GPS geolocation is not supported in this browser. Paste a Google Maps link below.';
      return;
    }
    gpsBtn.disabled = true;
    gpsStatus.textContent = 'Detecting accurate GPS location (up to 6s)...';
    try {
      const pos = await detectAccuratePosition();
      gpsBtn.disabled = false;
      const acc = pos.coords.accuracy;
      const accText = formatAccuracy(acc);
      mapsLink.value = `${pos.coords.latitude.toFixed(6)}, ${pos.coords.longitude.toFixed(6)}`;
      if (acc > 300) {
        setCoords(pos.coords.latitude, pos.coords.longitude,
          `Approximate network/IP location (${accText}). PCs without GPS may be off — pick exact pin on Google Maps or choose a BiT area if needed.`,
          'gps-coarse');
      } else {
        setCoords(pos.coords.latitude, pos.coords.longitude, `GPS location attached (${accText}).`, 'gps');
      }
    } catch (err) {
      gpsBtn.disabled = false;
      gpsStatus.textContent = err && err.code === 1
        ? 'Location permission denied. You can paste a Google Maps link or pick a BiT building above.'
        : 'Unable to detect GPS location. You can paste a Google Maps link or pick a BiT building above.';
    }
  });

  mapsLink.addEventListener('input', () => {
    const raw = mapsLink.value.trim();
    if (!raw) { clearCoords(); return; }
    const parsed = parseGoogleMapsCoords(raw);
    if (parsed) setCoords(parsed.lat, parsed.lng, 'Google Maps coordinates recognized.');
    else {
      coords = null;
      gpsPreview.classList.add('hidden');
      gpsClear.classList.remove('hidden');
      gpsStatus.textContent = 'Paste a full Google Maps URL with coordinates (e.g. @11.5975,37.3955) or "lat, lng".';
    }
  });

  gpsClear.addEventListener('click', clearCoords);

  const desc = form.description;
  desc.addEventListener('input', () => { root.querySelector('#desc-count').textContent = desc.value.length + ' / 5000'; });

  function addFiles(list) {
    imgError.textContent = '';
    for (const f of list) {
      if (!['image/jpeg', 'image/png'].includes(f.type)) { imgError.textContent = `"${f.name}" is not allowed. Only JPG and PNG images are accepted.`; continue; }
      if (f.size > MAX_BYTES) { imgError.textContent = `"${f.name}" is larger than 5 MB.`; continue; }
      if (files.length >= MAX_FILES) { imgError.textContent = `You can attach at most ${MAX_FILES} images.`; break; }
      files.push(f);
    }
    drawPreviews();
  }
  function drawPreviews() {
    urls.splice(0).forEach((u) => URL.revokeObjectURL(u));
    previews.innerHTML = files.map((f, i) => {
      const u = URL.createObjectURL(f); urls.push(u);
      return `<div class="preview"><img src="${u}" alt="${esc(f.name)}"><button type="button" data-rm="${i}" aria-label="Remove ${esc(f.name)}">&times;</button><span class="sz">${formatBytes(f.size)}</span></div>`;
    }).join('');
    previews.querySelectorAll('[data-rm]').forEach((b) => b.addEventListener('click', () => { files.splice(Number(b.dataset.rm), 1); drawPreviews(); }));
  }
  drop.addEventListener('click', () => input.click());
  drop.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); input.click(); } });
  input.addEventListener('change', () => { addFiles([...input.files]); input.value = ''; });
  ['dragenter', 'dragover'].forEach((ev) => drop.addEventListener(ev, (e) => { e.preventDefault(); drop.classList.add('drag'); }));
  ['dragleave', 'drop'].forEach((ev) => drop.addEventListener(ev, (e) => { e.preventDefault(); drop.classList.remove('drag'); }));
  drop.addEventListener('drop', (e) => addFiles([...e.dataTransfer.files]));

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clearErrors(form);
    root.querySelector('#form-msg').innerHTML = '';
    const errors = {};
    if (!form.categoryId.value) errors.categoryId = 'Select a category.';
    if (!form.incidentDatetime.value) errors.incidentDatetime = 'Enter when the incident happened.';
    else if (new Date(form.incidentDatetime.value) > new Date(Date.now() + 5 * 60000)) errors.incidentDatetime = 'The date cannot be in the future.';
    if (form.location.value.trim().length < 3) errors.location = 'Enter the location (at least 3 characters).';
    if (form.description.value.trim().length < 10) errors.description = 'Describe the incident (at least 10 characters).';
    if (showFieldErrors(form, errors)) return;

    const submitAnonymous = !isLoggedIn || Boolean(form.anonymous && form.anonymous.checked);
    const fd = new FormData();
    fd.append('categoryId', form.categoryId.value);
    fd.append('incidentDatetime', form.incidentDatetime.value);
    fd.append('location', form.location.value.trim());
    fd.append('description', form.description.value.trim());
    fd.append('urgent', form.urgent.checked ? 'true' : 'false');
    fd.append('anonymous', submitAnonymous ? 'true' : 'false');
    if (coords) {
      fd.append('latitude', String(coords.lat));
      fd.append('longitude', String(coords.lng));
    }
    files.forEach((f) => fd.append('images', f, f.name));

    const btn = form.querySelector('button[type=submit]');
    setLoading(btn, true);
    try {
      const endpoint = isLoggedIn ? '/api/incidents' : '/api/incidents/anonymous';
      const created = await request(endpoint, { method: 'POST', body: fd });
      toast('Report ' + created.reference + ' submitted.', 'success');
      if (submitAnonymous) {
        const catName = created.categoryName || (created.category && created.category.name) || '';
        root.innerHTML = `
          <div class="card stack">
            <div class="alert alert-success" role="status">${icon('check')}<span><strong>Anonymous report submitted.</strong> Your identity was not recorded.</span></div>
            <h2>Reference: <span class="mono">${esc(created.reference)}</span></h2>
            <dl class="kv">
              <dt>Status</dt><dd><span class="badge st-SUBMITTED">${esc(created.statusLabel || 'Submitted')}</span>${created.urgent ? ' <span class="badge pr-CRITICAL">Urgent</span>' : ''}</dd>
              ${catName ? `<dt>Category</dt><dd>${esc(catName)}</dd>` : ''}
              <dt>Location</dt><dd>${esc(created.location)}</dd>
              <dt>Incident time</dt><dd>${fmtDateTime(created.incidentDatetime)}</dd>
              <dt>Submitted</dt><dd>${fmtDateTime(created.createdAt)}</dd>
            </dl>
            <p class="muted small">Save reference <strong class="mono">${esc(created.reference)}</strong> for your records. Campus safety administrators have been notified.</p>
            <div class="row wrap">
              <a class="btn btn-primary" href="/user/submit-incident.html">Submit another report</a>
              <a class="btn" href="${isLoggedIn ? '/user/dashboard.html' : '/'}">${isLoggedIn ? 'Go to Dashboard' : 'Back to Home'}</a>
            </div>
          </div>`;
        window.scrollTo({ top: 0, behavior: 'smooth' });
      } else {
        window.location.href = '/user/incident-details.html?id=' + created.id;
      }
    } catch (err) {
      showFieldErrors(form, err.errors);
      root.querySelector('#form-msg').innerHTML = alertBox('error', err.message);
      setLoading(btn, false);
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  });
})();
