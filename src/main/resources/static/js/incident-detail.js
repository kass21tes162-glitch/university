// Incident details for all three roles. The server decides what each role receives and may do;
// this page only renders the permitted actions it is told about.
import { get, post, put, del } from './api.js';
import { mountIncidentCollab } from './incident-collab.js';
import { icon } from './icons.js';
import {
  esc, STATUS, statusBadge, priorityBadge, fmtDateTime, formatBytes, openModal, confirmDialog, toast, setLoading,
  skeletonRows, errorState, emptyState, PRIORITY
} from './ui.js';

const FLOW = ['SUBMITTED', 'UNDER_REVIEW', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'];

const ACTION_LABEL = {
  'SUBMITTED>UNDER_REVIEW': ['Start review', 'btn-primary'],
  'ASSIGNED>IN_PROGRESS': ['Start work', 'btn-primary'],
  'IN_PROGRESS>RESOLVED': ['Mark completed for review', 'btn-success'],
  'RESOLVED>CLOSED': ['Close incident', 'btn-success'],
  'RESOLVED>IN_PROGRESS': ['Send back for rework', 'btn-danger'],
  'CLOSED>UNDER_REVIEW': ['Reopen report', 'btn-primary']
};

const TYPE_LABEL = {
  SUBMISSION: 'Submitted', STATUS_CHANGE: 'Status change', ASSIGNMENT: 'Assignment',
  PRIORITY_CHANGE: 'Priority', CATEGORY_CHANGE: 'Category', NOTE: 'Note'
};

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export async function mountIncidentDetail({ user, root, backHref, backLabel }) {
  const id = new URLSearchParams(window.location.search).get('id');
  if (!id || !UUID_RE.test(id)) {
    root.innerHTML = `<div class="card">${emptyState('Incident not specified', 'Open an incident from the list.', 'alert')}</div>`;
    return;
  }
  const staff = user.role !== 'USER';
  let officers = null;
  let categories = null;

  async function load() {
    root.innerHTML = `<div class="card">${skeletonRows(8)}</div>`;
    try {
      render(await get('/api/incidents/' + id));
    } catch (e) {
      root.innerHTML = `<div class="card">${errorState(e.status === 404 ? 'This incident does not exist or you do not have access to it.' : e.message)}
        <div class="center"><a class="btn btn-sm" href="${backHref}">${esc(backLabel)}</a></div></div>`;
      const r = root.querySelector('#retry');
      if (r) r.addEventListener('click', load);
    }
  }

  function stepper(status) {
    const cur = FLOW.indexOf(status);
    return `<div class="stepper" aria-label="Progress">${FLOW.map((s, i) =>
      `<div class="step ${i < cur ? 'done' : ''} ${i === cur ? 'current' : ''}">${esc(STATUS[s])}</div>`).join('')}</div>`;
  }

  function render(d) {
    root.innerHTML = `
      <div class="page-head">
        <div><a href="${backHref}" class="small">&larr; ${esc(backLabel)}</a>
          <h1 class="mt-1"><span class="mono">${esc(d.reference)}</span> &middot; ${esc(d.category.name)}</h1>
          <div class="row mt-1">${statusBadge(d.status)}${staff ? priorityBadge(d.priority) : ''}${d.urgent ? '<span class="badge pr-CRITICAL">Urgent</span>' : ''}
            <span class="muted small">Reported ${fmtDateTime(d.createdAt)}</span></div></div>
      </div>
      <div class="card mb-2">${stepper(d.status)}</div>
      <div class="grid grid-main">
        <div class="stack">
          <div class="card">
            <div class="card-head"><h2>Incident information</h2></div>
            <dl class="kv">
              <dt>Category</dt><dd>${esc(d.category.name)}</dd>
              <dt>Location</dt><dd>${esc(d.location)}</dd>
              ${d.latitude != null && d.longitude != null ? `<dt>Google Maps</dt><dd><a class="btn btn-sm" href="https://www.google.com/maps?q=${encodeURIComponent(d.latitude + ',' + d.longitude)}" target="_blank" rel="noopener noreferrer">${icon('pin')}Open in Google Maps (${d.latitude.toFixed(5)}, ${d.longitude.toFixed(5)})</a></dd>` : ''}
              <dt>Date &amp; time</dt><dd>${fmtDateTime(d.incidentDatetime)}</dd>
              <dt>Last updated</dt><dd>${fmtDateTime(d.updatedAt)}</dd>
              ${d.closedAt ? `<dt>Closed on</dt><dd>${fmtDateTime(d.closedAt)}</dd>` : ''}
              ${staff && d.exportedAt ? `<dt>Exported to Excel</dt><dd>${fmtDateTime(d.exportedAt)}</dd>` : ''}
              ${staff ? (d.reporter
                ? `<dt>Reporter</dt><dd>${esc(d.reporter.fullName)}<span class="sub muted small"> &middot; ${esc(d.reporter.email)}${d.reporter.phone ? ' &middot; ' + esc(d.reporter.phone) : ''}</span></dd>`
                : `<dt>Reporter</dt><dd><span class="badge">Anonymous</span> <span class="muted small">Identity not recorded</span></dd>`) : ''}
              ${staff ? `<dt>Assigned officer</dt><dd>${d.assignedOfficer ? esc(d.assignedOfficer.fullName) : '<span class="faint">Not assigned yet</span>'}</dd>`
                      : `<dt>Assignment</dt><dd>${d.assigned ? 'A security officer is handling your report' : '<span class="faint">Waiting for assignment</span>'}</dd>`}
            </dl>
            <h3 class="mt-3 mb-1">Description</h3>
            <div class="desc">${esc(d.description)}</div>
            <h3 class="mt-3 mb-1">Supporting images (${d.images.length})</h3>
            ${d.images.length ? `<div class="gallery">${d.images.map((im) => `
              <button type="button" data-img="${esc(im.url)}" data-name="${esc(im.originalFileName)}" aria-label="View ${esc(im.originalFileName)}">
                <img src="${esc(im.url)}" alt="${esc(im.originalFileName)}" loading="lazy"></button>`).join('')}</div>`
              : '<p class="muted small">No images were attached.</p>'}
          </div>
          ${staff ? assignmentCard(d) : ''}
          <div id="collab-left" class="stack"></div>
        </div>
        <div class="stack">
          ${staff ? actionsCard(d) : ''}
          <div id="collab-right" class="stack"></div>
          <div class="card">
            <div class="card-head"><h2>${staff ? 'Update history' : 'Progress updates'}</h2></div>
            ${timeline(d)}
          </div>
        </div>
      </div>`;
    wire(d);
    mountIncidentCollab({ root, incident: d, user });
  }

  function timeline(d) {
    if (!d.updates.length) return '<p class="muted small">No updates yet.</p>';
    return `<ol class="timeline">${d.updates.map((u) => `
      <li class="t-${esc(u.updateType)}">
        <div><strong>${esc(u.authorName)}</strong>${u.authorRole ? ` <span class="muted small">(${esc(u.authorRole)})</span>` : ''}
          ${staff && !u.visibleToReporter ? '<span class="tag-internal">internal</span>' : ''}</div>
        <div class="when">${fmtDateTime(u.createdAt)} &middot; ${esc(TYPE_LABEL[u.updateType] || u.updateType)}${u.statusLabel ? ` &middot; <span class="badge st-${esc(u.status)}">${esc(u.statusLabel)}</span>` : ''}</div>
        <div class="text">${esc(u.note)}</div>
      </li>`).join('')}</ol>`;
  }

  function assignmentCard(d) {
    return `<div class="card"><div class="card-head"><h2>Assignment history</h2></div>
      ${d.assignments.length ? `<div class="table-wrap"><table><thead><tr><th>Officer</th><th>Assigned by</th><th>When</th><th>Note</th></tr></thead><tbody>
        ${d.assignments.map((a) => `<tr><td>${esc(a.officerName)}</td><td>${esc(a.assignedByName)}</td><td class="nowrap">${fmtDateTime(a.assignedAt)}</td><td>${a.note ? esc(a.note) : '<span class="faint">&mdash;</span>'}</td></tr>`).join('')}
        </tbody></table></div>` : '<p class="muted small">This incident has not been assigned yet.</p>'}</div>`;
  }

  function actionsCard(d) {
    const a = d.actions;
    const parts = [];
    if (a.statusTransitions.length) {
      parts.push(`<div class="stack-sm"><div class="label">Workflow</div><div class="row">${a.statusTransitions.map((t) => {
        const [label, cls] = ACTION_LABEL[d.status + '>' + t.status] || ['Change to ' + t.label, 'btn'];
        return `<button class="btn ${cls}" type="button" data-status="${esc(t.status)}">${esc(label)}</button>`;
      }).join('')}</div></div>`);
    }
    if (a.canAssign) {
      parts.push(`<form id="assign-form" class="stack-sm" novalidate>
        <div class="label">${d.assignedOfficer ? 'Reassign officer' : 'Assign to a security officer'}</div>
        <div class="field"><select name="officerId" id="assign-officer" aria-label="Security officer"><option value="">Loading officers...</option></select></div>
        <div class="field"><textarea class="input" name="note" maxlength="500" rows="2" placeholder="Instructions for the officer (optional, internal)"></textarea><div class="field-error"></div></div>
        <button class="btn btn-primary" type="submit">${icon('userCheck')}${d.assignedOfficer ? 'Reassign' : 'Assign officer'}</button>
      </form>`);
    }
    if (a.canChangePriority) {
      parts.push(`<form id="triage-form" class="stack-sm" novalidate>
        <div class="label">Priority &amp; category</div>
        <div class="form-grid">
          <div class="field"><select name="priority" aria-label="Priority">${Object.keys(PRIORITY).map((p) => `<option value="${p}" ${p === d.priority ? 'selected' : ''}>${PRIORITY[p]}</option>`).join('')}</select></div>
          <div class="field"><select name="categoryId" id="triage-category" aria-label="Category"><option value="${d.category.id}">${esc(d.category.name)}</option></select></div>
        </div>
        <button class="btn" type="submit">Save changes</button>
      </form>`);
    }
    if (a.canAddNote) {
      parts.push(`<form id="note-form" class="stack-sm" novalidate>
        <div class="label">Add progress note</div>
        <div class="field"><textarea class="input" name="note" rows="3" maxlength="2000" placeholder="Describe what was done or found..."></textarea><div class="field-error"></div></div>
        <label class="check"><input type="checkbox" name="visibleToReporter"> Visible to the reporter</label>
        <button class="btn" type="submit">Add note</button>
      </form>`);
    }
    if (user.role === 'ADMIN') {
      parts.push(a.canDelete
        ? `<div class="stack-sm"><div class="label">Archive &amp; remove</div>
            <button class="btn btn-danger" id="del-incident-btn" type="button">${icon('trash')}Delete exported incident</button></div>`
        : `<div class="muted small">Export this report to Excel (CSV) from Incident Management before deleting it.</div>`);
    }
    if (!parts.length) {
      parts.push('<p class="muted small">No actions are available for this incident in its current status.</p>');
    }
    return `<div class="card"><div class="card-head"><h2>Actions</h2></div><div class="stack">${parts.join('<hr class="faint">')}</div></div>`;
  }

  function wire(d) {
    root.querySelectorAll('[data-img]').forEach((b) => b.addEventListener('click', () => {
      openModal(`<div class="lightbox center"><img src="${esc(b.dataset.img)}" alt="${esc(b.dataset.name)}">
        <div class="modal-actions"><button class="btn" type="button" data-close>Close</button></div></div>`);
    }));

    root.querySelectorAll('[data-status]').forEach((b) => b.addEventListener('click', () => statusDialog(d, b.dataset.status)));

    const assignForm = root.querySelector('#assign-form');
    if (assignForm) {
      (async () => {
        try {
          officers = officers || await get('/api/admin/officers');
          const sel = assignForm.querySelector('#assign-officer');
          sel.innerHTML = '<option value="">Select an officer...</option>' + officers.map((o) =>
            `<option value="${o.id}">${esc(o.fullName)} (${o.activeIncidents} active)</option>`).join('');
          if (!officers.length) sel.innerHTML = '<option value="">No active officers - create one in User Management</option>';
        } catch (e) { toast(e.message, 'error'); }
      })();
      assignForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = assignForm.querySelector('button[type=submit]');
        const officerId = assignForm.officerId.value;
        if (!officerId) { toast('Please select an officer.', 'error'); return; }
        setLoading(btn, true);
        try {
          render(await post(`/api/incidents/${id}/assign`, { officerId, note: assignForm.note.value }));
          toast('Officer assigned.', 'success');
        } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
      });
    }

    const triage = root.querySelector('#triage-form');
    if (triage) {
      (async () => {
        try {
          categories = categories || await get('/api/categories');
          const sel = triage.querySelector('#triage-category');
          const list = categories.some((c) => c.id === d.category.id) ? categories : [{ id: d.category.id, name: d.category.name }, ...categories];
          sel.innerHTML = list.map((c) => `<option value="${c.id}" ${c.id === d.category.id ? 'selected' : ''}>${esc(c.name)}</option>`).join('');
        } catch (e) { /* keep current category option */ }
      })();
      triage.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = triage.querySelector('button[type=submit]');
        setLoading(btn, true);
        try {
          let latest = d;
          if (triage.priority.value !== d.priority) latest = await put(`/api/incidents/${id}/priority`, { priority: triage.priority.value });
          if (Number(triage.categoryId.value) !== d.category.id) latest = await put(`/api/incidents/${id}/category`, { categoryId: Number(triage.categoryId.value) });
          toast(latest === d ? 'Nothing to change.' : 'Changes saved.', latest === d ? 'info' : 'success');
          render(latest);
        } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
      });
    }

    const noteForm = root.querySelector('#note-form');
    if (noteForm) {
      noteForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = noteForm.querySelector('button[type=submit]');
        const text = noteForm.note.value.trim();
        const err = noteForm.querySelector('.field-error');
        err.textContent = '';
        if (!text) { err.textContent = 'Please write a note.'; return; }
        setLoading(btn, true);
        try {
          render(await post(`/api/incidents/${id}/updates`, { note: text, visibleToReporter: noteForm.visibleToReporter.checked }));
          toast('Note added.', 'success');
        } catch (e2) { toast(e2.message, 'error'); setLoading(btn, false); }
      });
    }

    const delBtn = root.querySelector('#del-incident-btn');
    if (delBtn) {
      delBtn.addEventListener('click', async () => {
        if (!(await confirmDialog({
          title: 'Delete exported incident',
          message: `Permanently delete ${d.reference}? This removes all images, updates, and comments for this incident.`,
          confirmText: 'Delete',
          danger: true
        }))) return;
        setLoading(delBtn, true);
        try {
          await del(`/api/admin/incidents/${id}`);
          toast(`Deleted ${d.reference}.`, 'success');
          window.location.href = backHref;
        } catch (err) { toast(err.message, 'error'); setLoading(delBtn, false); }
      });
    }
  }

  function statusDialog(d, target) {
    const isReopen = d.status === 'CLOSED' && target === 'UNDER_REVIEW';
    const [label, cls] = ACTION_LABEL[d.status + '>' + target] || ['Confirm', 'btn-primary'];
    const noteRequired = isReopen || target === 'RESOLVED' || (d.status === 'RESOLVED' && target === 'IN_PROGRESS');
    const confirmMessages = {
      'CLOSED>UNDER_REVIEW': {
        title: 'Confirm reopen closed incident',
        message: `Reopen ${d.reference}? Previous status and audit history will be preserved and the report will return to Under Review.`,
        confirmText: 'Reopen report',
        danger: false
      },
      'RESOLVED>CLOSED': {
        title: 'Confirm close incident',
        message: `Mark ${d.reference} as Closed? An administrator can reopen it later if new information emerges.`,
        confirmText: 'Close incident',
        danger: false
      },
      'RESOLVED>IN_PROGRESS': {
        title: 'Confirm return for rework',
        message: `Send ${d.reference} back to In Progress for further investigation?`,
        confirmText: 'Send back',
        danger: true
      },
      'IN_PROGRESS>RESOLVED': {
        title: 'Confirm mark resolved',
        message: `Confirm ${d.reference} has been resolved and is ready for administrator closure?`,
        confirmText: 'Mark completed',
        danger: false
      }
    };
    const m = openModal(`
      <h2>${esc(label)}</h2>
      <p class="muted">${esc(STATUS[d.status])} &rarr; <strong>${esc(STATUS[target])}</strong></p>
      <form id="st-form" class="stack" novalidate>
        <div class="field"><label for="st-note">${isReopen ? 'Reason for reopening' : 'Note'} ${noteRequired ? '<span class="req">*</span>' : '(optional)'}</label>
          <textarea class="input" id="st-note" name="note" rows="4" maxlength="2000" placeholder="${isReopen ? 'Explain why this closed report needs to be reopened...' : (noteRequired ? 'Summarise what was done...' : 'Add a note for the history...')}"></textarea>
          <div class="field-error"></div></div>
        <label class="check"><input type="checkbox" name="visible" checked> Show this note to the reporter</label>
        <div class="modal-actions"><button class="btn" type="button" data-close>Cancel</button>
          <button class="btn ${cls}" type="submit">${esc(label)}</button></div>
      </form>`);
    const form = m.el.querySelector('#st-form');
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const note = form.note.value.trim();
      const err = form.querySelector('.field-error');
      err.textContent = '';
      if (noteRequired && !note) {
        err.textContent = isReopen ? 'Please provide a reason to reopen this report.' : 'A note is required for this change.';
        return;
      }
      const confirmCfg = confirmMessages[d.status + '>' + target];
      if (confirmCfg && !(await confirmDialog(confirmCfg))) return;
      const btn = form.querySelector('button[type=submit]');
      setLoading(btn, true);
      try {
        const updated = isReopen
          ? await post(`/api/incidents/${id}/reopen`, { reason: note, visibleToReporter: form.visible.checked })
          : await post(`/api/incidents/${id}/status`, { status: target, note, visibleToReporter: form.visible.checked });
        m.close();
        render(updated);
        toast(isReopen ? 'Incident reopened and moved to Under Review.' : 'Status updated to ' + STATUS[target] + '.', 'success');
      } catch (err2) { toast(err2.message, 'error'); setLoading(btn, false); }
    });
  }

  await load();
}
