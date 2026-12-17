// Incident collaboration panels: Comments, Witnesses, Evidence Notes, Escalations, Feedback, and SLA Status.
import { get, post, put, del } from './api.js';
import { icon } from './icons.js';
import { esc, fmtDateTime, toast, setLoading, PRIORITY, enforcePhoneInput, validatePhone } from './ui.js';

const EVIDENCE_TYPES = [
  ['CCTV', 'CCTV Footage'],
  ['PHYSICAL_ITEM', 'Physical Item'],
  ['DOCUMENT', 'Document'],
  ['DIGITAL_LOG', 'Digital Log'],
  ['OTHER', 'Other']
];

export function mountIncidentCollab({ root, incident, user }) {
  const id = incident.id;
  const staff = user.role !== 'USER';
  const isAdmin = user.role === 'ADMIN';
  const closed = incident.status === 'CLOSED';
  const resolvedOrClosed = incident.status === 'RESOLVED' || incident.status === 'CLOSED';

  const leftHost = root.querySelector('#collab-left');
  const rightHost = root.querySelector('#collab-right');
  if (!leftHost || !rightHost) return;

  leftHost.innerHTML = `
    <div class="card" id="sec-comments"><div class="card-head"><h2>Discussion comments</h2></div><div class="muted small">Loading...</div></div>
    <div class="card" id="sec-witnesses"><div class="card-head"><h2>Witnesses</h2></div><div class="muted small">Loading...</div></div>
    ${staff ? `<div class="card" id="sec-evidence"><div class="card-head"><h2>Chain-of-custody evidence</h2></div><div class="muted small">Loading...</div></div>` : ''}
    ${staff ? `<div class="card" id="sec-escalations"><div class="card-head"><h2>Escalations</h2></div><div class="muted small">Loading...</div></div>` : ''}`;

  rightHost.innerHTML = `
    ${staff ? `<div class="card" id="sec-sla"><div class="card-head"><h2>SLA target &amp; status</h2></div><div class="muted small">Loading...</div></div>` : ''}
    ${resolvedOrClosed ? `<div class="card" id="sec-feedback"><div class="card-head"><h2>Reporter feedback</h2></div><div class="muted small">Loading...</div></div>` : ''}`;

  loadComments();
  loadWitnesses();
  if (staff) {
    loadEvidence();
    loadEscalations();
    loadSla();
  }
  if (resolvedOrClosed) {
    loadFeedback();
  }

  async function loadComments() {
    const box = leftHost.querySelector('#sec-comments');
    try {
      const list = await get(`/api/incidents/${id}/comments`);
      box.innerHTML = `
        <div class="card-head"><h2>Discussion comments (${list.length})</h2></div>
        <div class="stack-sm">
          ${list.length ? list.map((c) => `
            <div class="card" style="padding:.75rem;background:var(--surface-2)">
              <div class="row between">
                <div><strong>${esc(c.authorName)}</strong>${c.authorRole ? ` <span class="muted small">(${esc(c.authorRole)})</span>` : ''}
                  ${c.internalOnly ? '<span class="tag-internal">internal</span>' : ''}
                  ${c.edited ? '<span class="muted small"> &middot; edited</span>' : ''}</div>
                <div class="row">
                  <span class="muted small">${fmtDateTime(c.createdAt)}</span>
                  ${(c.mine || isAdmin) ? `<button class="btn btn-sm btn-ghost" data-del-comment="${c.id}" type="button" title="Delete">${icon('trash')}</button>` : ''}
                </div>
              </div>
              <div class="mt-1">${esc(c.body)}</div>
            </div>`).join('') : '<p class="muted small">No comments yet.</p>'}
          ${!closed ? `
            <form id="comment-form" class="stack-sm mt-2" novalidate>
              <textarea class="input" name="body" rows="2" maxlength="2000" placeholder="Write a comment..."></textarea>
              <div class="row between wrap">
                ${staff ? '<label class="check"><input type="checkbox" name="internalOnly"> Internal staff only</label>' : '<span></span>'}
                <button class="btn btn-sm btn-primary" type="submit">Post comment</button>
              </div>
            </form>` : '<p class="muted small">Comments are closed for closed incidents.</p>'}
        </div>`;
      box.querySelectorAll('[data-del-comment]').forEach((b) => b.addEventListener('click', async () => {
        try {
          await del(`/api/incidents/${id}/comments/${b.dataset.delComment}`);
          toast('Comment deleted.', 'success');
          loadComments();
        } catch (e) { toast(e.message, 'error'); }
      }));
      const form = box.querySelector('#comment-form');
      if (form) {
        form.addEventListener('submit', async (e) => {
          e.preventDefault();
          const body = form.body.value.trim();
          if (!body) { toast('Write a comment first.', 'error'); return; }
          const btn = form.querySelector('button[type=submit]');
          setLoading(btn, true);
          try {
            await post(`/api/incidents/${id}/comments`, {
              body,
              internalOnly: form.internalOnly ? form.internalOnly.checked : false
            });
            toast('Comment posted.', 'success');
            loadComments();
          } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
        });
      }
    } catch (e) { box.innerHTML = `<div class="card-head"><h2>Discussion comments</h2></div><p class="muted small">${esc(e.message)}</p>`; }
  }

  async function loadWitnesses() {
    const box = leftHost.querySelector('#sec-witnesses');
    try {
      const list = await get(`/api/incidents/${id}/witnesses`);
      box.innerHTML = `
        <div class="card-head"><h2>Witnesses (${list.length})</h2></div>
        <div class="stack-sm">
          ${list.length ? `<div class="table-wrap"><table><thead><tr><th>Name</th><th>Affiliation</th><th>Contact</th><th>Status</th>${staff ? '<th></th>' : ''}</tr></thead><tbody>
            ${list.map((w) => `<tr>
              <td><strong>${esc(w.fullName)}</strong>${w.statement ? `<div class="muted small">${esc(w.statement)}</div>` : ''}</td>
              <td>${w.affiliation ? esc(w.affiliation) : '&mdash;'}</td>
              <td class="small">${[w.phone, w.email].filter(Boolean).map(esc).join(' &middot; ') || '&mdash;'}</td>
              <td><span class="badge acc-${w.contacted ? 'ACTIVE' : 'INACTIVE'}">${w.contacted ? 'Contacted' : 'Pending'}</span></td>
              ${staff ? `<td class="right">${!w.contacted ? `<button class="btn btn-sm" type="button" data-contact-w="${w.id}">Mark contacted</button>` : ''}</td>` : ''}
            </tr>`).join('')}</tbody></table></div>` : '<p class="muted small">No witnesses recorded.</p>'}
          ${!closed ? `
            <form id="witness-form" class="form-grid mt-2" novalidate>
              <div class="field"><input class="input" name="fullName" maxlength="120" placeholder="Witness full name *"></div>
              <div class="field"><input class="input" name="affiliation" maxlength="80" placeholder="Role (Student / Staff)"></div>
              <div class="field"><input class="input" name="phone" maxlength="30" placeholder="Phone (optional, max 12 digits)"><div class="field-error"></div></div>
              <div class="field"><input class="input" name="email" maxlength="150" placeholder="Email (optional)"></div>
              <div class="field full"><input class="input" name="statement" maxlength="2000" placeholder="Short statement or observation (optional)"></div>
              <div class="full row end"><button class="btn btn-sm" type="submit">${icon('plus')}Add witness</button></div>
            </form>` : ''}
        </div>`;
      const byId = Object.fromEntries(list.map((w) => [w.id, w]));
      box.querySelectorAll('[data-contact-w]').forEach((b) => b.addEventListener('click', async () => {
        const w = byId[b.dataset.contactW];
        try {
          await put(`/api/incidents/${id}/witnesses/${w.id}`, {
            fullName: w.fullName, phone: w.phone, email: w.email,
            affiliation: w.affiliation, statement: w.statement, contacted: true
          });
          toast('Witness marked as contacted.', 'success');
          loadWitnesses();
        } catch (e) { toast(e.message, 'error'); }
      }));
      const form = box.querySelector('#witness-form');
      if (form) {
        enforcePhoneInput(form.phone);
        form.addEventListener('submit', async (e) => {
          e.preventDefault();
          if (!form.fullName.value.trim()) { toast('Witness name is required.', 'error'); return; }
          const phoneErr = validatePhone(form.phone.value);
          if (phoneErr) {
            const field = form.phone.closest('.field');
            field?.classList.add('invalid');
            const errEl = field?.querySelector('.field-error');
            if (errEl) errEl.textContent = phoneErr;
            toast(phoneErr, 'error');
            return;
          }
          const btn = form.querySelector('button[type=submit]');
          setLoading(btn, true);
          try {
            await post(`/api/incidents/${id}/witnesses`, {
              fullName: form.fullName.value,
              affiliation: form.affiliation.value || null,
              phone: form.phone.value || null,
              email: form.email.value || null,
              statement: form.statement.value || null
            });
            toast('Witness added.', 'success');
            loadWitnesses();
          } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
        });
      }
    } catch (e) { box.innerHTML = `<div class="card-head"><h2>Witnesses</h2></div><p class="muted small">${esc(e.message)}</p>`; }
  }

  async function loadEvidence() {
    const box = leftHost.querySelector('#sec-evidence');
    try {
      const list = await get(`/api/incidents/${id}/evidence`);
      box.innerHTML = `
        <div class="card-head"><h2>Chain-of-custody evidence (${list.length})</h2></div>
        <div class="stack-sm">
          ${list.length ? list.map((ev) => `
            <div class="card" style="padding:.75rem;background:var(--surface-2)">
              <div class="row between wrap">
                <div><strong>${esc(ev.title)}</strong> <span class="badge">${esc(ev.evidenceTypeLabel)}</span></div>
                <div class="row">
                  ${ev.verified ? `<span class="badge acc-ACTIVE">Verified by ${esc(ev.verifiedByName)}</span>`
                    : (isAdmin ? `<button class="btn btn-sm btn-success" type="button" data-verify-ev="${ev.id}">Verify</button>` : '<span class="muted small">Pending verification</span>')}
                </div>
              </div>
              <div class="mt-1 small">${esc(ev.note)}</div>
              <div class="muted small mt-1">Recorded by ${esc(ev.recordedByName)} &middot; ${fmtDateTime(ev.createdAt)}${ev.storageReference ? ' &middot; Ref: ' + esc(ev.storageReference) : ''}</div>
            </div>`).join('') : '<p class="muted small">No evidence notes recorded.</p>'}
          ${!closed ? `
            <form id="evidence-form" class="form-grid mt-2" novalidate>
              <div class="field"><input class="input" name="title" maxlength="150" placeholder="Evidence title *"></div>
              <div class="field"><select name="evidenceType">${EVIDENCE_TYPES.map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}</select></div>
              <div class="field full"><input class="input" name="storageReference" maxlength="255" placeholder="Archive / locker / CCTV ref (optional)"></div>
              <div class="field full"><textarea class="input" name="note" rows="2" maxlength="2000" placeholder="Describe the evidence and custody details..."></textarea></div>
              <div class="full row end"><button class="btn btn-sm" type="submit">${icon('plus')}Record evidence</button></div>
            </form>` : ''}
        </div>`;
      box.querySelectorAll('[data-verify-ev]').forEach((b) => b.addEventListener('click', async () => {
        try {
          await post(`/api/incidents/${id}/evidence/${b.dataset.verifyEv}/verify`, {});
          toast('Evidence verified.', 'success');
          loadEvidence();
        } catch (e) { toast(e.message, 'error'); }
      }));
      const form = box.querySelector('#evidence-form');
      if (form) {
        form.addEventListener('submit', async (e) => {
          e.preventDefault();
          const btn = form.querySelector('button[type=submit]');
          setLoading(btn, true);
          try {
            await post(`/api/incidents/${id}/evidence`, {
              title: form.title.value,
              evidenceType: form.evidenceType.value,
              storageReference: form.storageReference.value || null,
              note: form.note.value
            });
            toast('Evidence recorded.', 'success');
            loadEvidence();
          } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
        });
      }
    } catch (e) { box.innerHTML = `<div class="card-head"><h2>Evidence</h2></div><p class="muted small">${esc(e.message)}</p>`; }
  }

  async function loadEscalations() {
    const box = leftHost.querySelector('#sec-escalations');
    try {
      const list = await get(`/api/incidents/${id}/escalations`);
      box.innerHTML = `
        <div class="card-head"><h2>Escalations (${list.length})</h2></div>
        <div class="stack-sm">
          ${list.length ? list.map((es) => `
            <div class="card" style="padding:.75rem;background:var(--surface-2)">
              <div class="row between wrap">
                <div><strong>${esc(es.previousPriority)} &rarr; ${esc(es.newPriority)}</strong> <span class="muted small">by ${esc(es.escalatedByName)}</span></div>
                <div>${es.acknowledged ? `<span class="badge acc-ACTIVE">Ack by ${esc(es.acknowledgedByName)}</span>`
                  : (isAdmin ? `<button class="btn btn-sm btn-primary" type="button" data-ack-esc="${es.id}">Acknowledge</button>` : '<span class="tag-internal">Awaiting admin</span>')}</div>
              </div>
              <div class="mt-1 small">${esc(es.reason)}</div>
              <div class="muted small mt-1">${fmtDateTime(es.createdAt)}</div>
            </div>`).join('') : '<p class="muted small">No escalations.</p>'}
          ${!resolvedOrClosed ? `
            <form id="esc-form" class="form-grid mt-2" novalidate>
              <div class="field"><select name="newPriority">${Object.keys(PRIORITY).map((p) => `<option value="${p}" ${p === 'CRITICAL' ? 'selected' : ''}>Escalate to ${PRIORITY[p]}</option>`).join('')}</select></div>
              <div class="field"><input class="input" name="reason" maxlength="1000" placeholder="Escalation reason *"></div>
              <div class="full row end"><button class="btn btn-sm btn-danger" type="submit">Escalate incident</button></div>
            </form>` : ''}
        </div>`;
      box.querySelectorAll('[data-ack-esc]').forEach((b) => b.addEventListener('click', async () => {
        try {
          await post(`/api/incidents/${id}/escalations/${b.dataset.ackEsc}/acknowledge`, {});
          toast('Escalation acknowledged.', 'success');
          loadEscalations();
        } catch (e) { toast(e.message, 'error'); }
      }));
      const form = box.querySelector('#esc-form');
      if (form) {
        form.addEventListener('submit', async (e) => {
          e.preventDefault();
          const btn = form.querySelector('button[type=submit]');
          setLoading(btn, true);
          try {
            await post(`/api/incidents/${id}/escalations`, {
              newPriority: form.newPriority.value,
              reason: form.reason.value
            });
            toast('Incident escalated.', 'success');
            loadEscalations();
            loadSla();
          } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
        });
      }
    } catch (e) { box.innerHTML = `<div class="card-head"><h2>Escalations</h2></div><p class="muted small">${esc(e.message)}</p>`; }
  }

  async function loadSla() {
    const box = rightHost.querySelector('#sec-sla');
    try {
      const s = await get(`/api/incidents/${id}/sla`);
      box.innerHTML = `
        <div class="card-head"><h2>SLA target &amp; status</h2>
          <span class="badge acc-${s.resolutionBreached ? 'INACTIVE' : 'ACTIVE'}">${s.resolutionBreached ? 'Breached' : 'On track'}</span></div>
        <dl class="kv">
          <dt>Policy</dt><dd>${esc(s.policyName)}</dd>
          <dt>Response due</dt><dd>${fmtDateTime(s.responseDeadline)}</dd>
          <dt>Escalation at</dt><dd>${fmtDateTime(s.escalationDeadline)} ${s.escalationDue ? '<span class="tag-internal">Due</span>' : ''}</dd>
          <dt>Resolution due</dt><dd>${fmtDateTime(s.resolutionDeadline)}</dd>
        </dl>`;
    } catch (e) {
      box.innerHTML = `<div class="card-head"><h2>SLA target &amp; status</h2></div><p class="muted small">${esc(e.message)}</p>`;
    }
  }

  async function loadFeedback() {
    const box = rightHost.querySelector('#sec-feedback');
    try {
      const f = await get(`/api/incidents/${id}/feedback`);
      box.innerHTML = `
        <div class="card-head"><h2>Reporter feedback</h2><span class="badge acc-ACTIVE">${f.rating} / 5</span></div>
        <dl class="kv">
          <dt>Overall rating</dt><dd>${'&#9733;'.repeat(f.rating)}${'&#9734;'.repeat(5 - f.rating)} (${f.rating}/5)</dd>
          ${f.responseSpeedRating ? `<dt>Response speed</dt><dd>${f.responseSpeedRating} / 5</dd>` : ''}
          ${f.comment ? `<dt>Comment</dt><dd>${esc(f.comment)}</dd>` : ''}
          <dt>Submitted</dt><dd>${fmtDateTime(f.createdAt)}</dd>
        </dl>`;
    } catch (e) {
      if (e.status === 404 && user.role === 'USER') {
        box.innerHTML = `
          <div class="card-head"><h2>Rate resolution</h2></div>
          <form id="fb-form" class="stack-sm" novalidate>
            <div class="form-grid">
              <div class="field"><label>Overall (1-5)</label><select name="rating"><option value="5">5 - Excellent</option><option value="4">4 - Good</option><option value="3">3 - Okay</option><option value="2">2 - Poor</option><option value="1">1 - Very poor</option></select></div>
              <div class="field"><label>Speed (1-5)</label><select name="responseSpeedRating"><option value="5">5</option><option value="4">4</option><option value="3">3</option><option value="2">2</option><option value="1">1</option></select></div>
            </div>
            <textarea class="input" name="comment" rows="2" maxlength="1000" placeholder="Optional feedback on how this was handled..."></textarea>
            <button class="btn btn-sm btn-primary" type="submit">Submit feedback</button>
          </form>`;
        const form = box.querySelector('#fb-form');
        form.addEventListener('submit', async (ev) => {
          ev.preventDefault();
          const btn = form.querySelector('button[type=submit]');
          setLoading(btn, true);
          try {
            await post(`/api/incidents/${id}/feedback`, {
              rating: Number(form.rating.value),
              responseSpeedRating: Number(form.responseSpeedRating.value),
              comment: form.comment.value || null
            });
            toast('Thank you for your feedback.', 'success');
            loadFeedback();
          } catch (err) { toast(err.message, 'error'); setLoading(btn, false); }
        });
      } else {
        box.innerHTML = `<div class="card-head"><h2>Reporter feedback</h2></div><p class="muted small">No feedback submitted yet.</p>`;
      }
    }
  }
}
