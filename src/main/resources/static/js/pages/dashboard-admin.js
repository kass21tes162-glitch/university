import { startPage } from '../page.js';
import { get, downloadFile } from '../api.js';
import { icon } from '../icons.js';
import { esc, STATUS, STATUS_COLORS, PRIORITY, PRIORITY_COLORS, skeletonCards, errorState, emptyState, incidentRows, applyWidths, toast, setLoading } from '../ui.js';
import { donut, barList, columns } from '../charts.js';
import { DETAIL } from '../shell.js';

startPage({ title: 'Admin Dashboard', roles: ['ADMIN'] }, async (user, root) => {
  root.innerHTML = `<div class="grid grid-4">${skeletonCards(4)}</div>`;
  async function load() {
    try {
      const d = await get('/api/dashboard');
      const t = d.totals;
      root.innerHTML = `
        <div class="page-head"><div><h1>Administration overview</h1><p>Live statistics from the incident database.</p></div>
          <div class="row wrap">
            <button class="btn" type="button" id="dash-export-xlsx">${icon('download')}Export Excel (.xlsx)</button>
            <a class="btn btn-primary" href="/admin/incidents.html">${icon('list')}Manage incidents</a>
          </div></div>
        <div class="grid grid-4 stagger">
          ${stat('Total incidents', t.total, t.createdToday + ' reported today', 'folder', 'purple')}
          ${stat('Needs your action', t.awaitingAction, 'To review, or ready to close', 'clock', 'amber')}
          ${stat('Critical open', t.criticalOpen, 'Highest priority', 'alert', 'red')}
          ${stat('Closed', t.closed, d.avgResolutionHours == null ? 'No closed incidents yet' : 'Avg. ' + d.avgResolutionHours + ' h to close', 'check', 'green')}
        </div>
        <div class="grid grid-3 mt-2">
          <div class="card"><div class="card-head"><h2>By status</h2></div>
            ${donut(Object.keys(STATUS).map((k) => ({ label: STATUS[k], value: d.byStatus[k], color: STATUS_COLORS[k] })), { total: t.total, centerLabel: 'Incidents' })}</div>
          <div class="card"><div class="card-head"><h2>By priority</h2></div>
            ${donut(Object.keys(PRIORITY).map((k) => ({ label: PRIORITY[k], value: d.byPriority[k] || 0, color: PRIORITY_COLORS[k] })), { total: t.total, centerLabel: 'Incidents' })}</div>
          <div class="card"><div class="card-head"><h2>By category</h2></div>
            ${Object.keys(d.byCategory).length ? barList(Object.entries(d.byCategory).map(([label, value]) => ({ label, value }))) : emptyState('No data', 'Categories appear once incidents exist.', 'chart')}</div>
        </div>
        <div class="card mt-2"><div class="card-head"><h2>Latest reports</h2><a class="btn btn-sm" href="/admin/incidents.html">View all</a></div>
            ${d.recent.length ? `<div class="table-wrap"><table class="table-stack"><thead><tr><th>Reference</th><th>Category / location</th><th>Reporter</th><th>Officer</th><th>Priority</th><th>Status</th><th>Reported</th></tr></thead>
              <tbody>${incidentRows(d.recent, { detailBase: DETAIL.ADMIN, showReporter: true, showOfficer: true })}</tbody></table></div>`
              : emptyState('No incidents yet', 'Reports submitted by students will appear here.', 'inbox')}</div>
        <div class="grid grid-2 mt-2">
            <div class="card"><div class="card-head"><h2>Incidents per month</h2></div>${columns(d.monthlyTrend)}</div>
            <div class="card"><div class="card-head"><h2>Officer workload</h2><span class="muted small">${d.activeOfficers} active officer(s)</span></div>
              ${d.officerWorkload.length ? `<div class="table-wrap"><table><thead><tr><th>Officer</th><th class="right">Active</th><th class="right">Resolved</th><th class="right">Closed</th></tr></thead><tbody>
                ${d.officerWorkload.map((o) => `<tr><td>${esc(o.fullName)}</td><td class="right">${o.active}</td><td class="right">${o.resolved}</td><td class="right">${o.closed}</td></tr>`).join('')}</tbody></table></div>`
                : emptyState('No officers', 'Create Security Officer accounts in User Management.', 'users', '<a class="btn btn-sm" href="/admin/users.html">Manage users</a>')}</div>
        </div>`;
      applyWidths(root);
      const exportXlsxBtn = root.querySelector('#dash-export-xlsx');
      if (exportXlsxBtn) {
        exportXlsxBtn.addEventListener('click', async () => {
          setLoading(exportXlsxBtn, true, 'Exporting...');
          try {
            await downloadFile('/api/admin/export/excel', 'ucsirs-system-export-' + new Date().toISOString().slice(0, 10) + '.xlsx');
            toast('Complete system Excel workbook (.xlsx) downloaded.', 'success');
          } catch (err) {
            toast(err.message, 'error');
          } finally {
            setLoading(exportXlsxBtn, false);
          }
        });
      }
    } catch (e) {
      root.innerHTML = `<div class="card">${errorState(e.message)}</div>`;
      root.querySelector('#retry').addEventListener('click', load);
    }
  }
  await load();
});

function stat(label, value, hint, ic, accent) {
  return `<div class="stat accent-${accent}"><div class="ico">${icon(ic)}</div><div class="label">${esc(label)}</div><div class="value">${value}</div><div class="hint">${esc(hint)}</div></div>`;
}
