// Reusable searchable incident table (My Reports, Assigned Incidents, Incident Management).
import { get, del, query, downloadFile } from './api.js';
import { esc, STATUS, PRIORITY, debounce, skeletonRows, emptyState, errorState, incidentRows, renderPager, toast, confirmDialog, setLoading } from './ui.js';
import { DETAIL } from './shell.js';
import { icon } from './icons.js';

export async function mountIncidentList({ user, root, fixedStatuses = null, emptyText }) {
  const role = user.role;
  const staff = role !== 'USER';
  const admin = role === 'ADMIN';
  const state = { page: 0, size: 10 };

  const [categories, officers] = await Promise.all([
    get('/api/categories' + (admin ? '?includeInactive=true' : '')),
    admin ? get('/api/admin/officers') : Promise.resolve([])
  ]);

  const opt = (items, labelFn, valFn) => items.map((i) => `<option value="${esc(valFn(i))}">${esc(labelFn(i))}</option>`).join('');
  const statusKeys = fixedStatuses || Object.keys(STATUS);

  root.innerHTML = `
    <div class="card mb-2">
      <form id="filters" class="filters" role="search" autocomplete="off">
        <div class="field wide"><label for="f-q">Search</label>
          <input class="input" id="f-q" name="q" type="search" placeholder="${staff ? 'Reference, location, category, reporter...' : 'Reference, location, category...'}" maxlength="100"></div>
        <div class="field"><label for="f-status">Status</label>
          <select id="f-status" name="status"><option value="">All statuses</option>${opt(statusKeys, (k) => STATUS[k], (k) => k)}</select></div>
        ${staff ? `<div class="field"><label for="f-priority">Priority</label>
          <select id="f-priority" name="priority"><option value="">All priorities</option>${opt(Object.keys(PRIORITY), (k) => PRIORITY[k], (k) => k)}</select></div>` : ''}
        <div class="field"><label for="f-category">Category</label>
          <select id="f-category" name="categoryId"><option value="">All categories</option>${opt(categories, (c) => c.name, (c) => c.id)}</select></div>
        ${admin ? `<div class="field"><label for="f-officer">Officer</label>
          <select id="f-officer" name="officerId"><option value="">Any officer</option>${opt(officers, (o) => o.fullName, (o) => o.id)}</select></div>` : ''}
        <div class="field"><label for="f-from">From</label><input class="input" id="f-from" name="from" type="date"></div>
        <div class="field"><label for="f-to">To</label><input class="input" id="f-to" name="to" type="date"></div>
        <div class="field"><label for="f-sort">Sort</label>
          <select id="f-sort" name="sort"><option value="newest">Newest first</option><option value="oldest">Oldest first</option><option value="updated">Recently updated</option></select></div>
        ${admin ? `<label class="check"><input type="checkbox" name="unassigned" id="f-unassigned"> Unassigned only</label>` : ''}
        <div class="row wrap"><button class="btn" type="button" id="f-reset">Reset</button>
          ${admin ? `<button class="btn btn-primary" type="button" id="f-export-xlsx">${icon('download')}Export Excel (.xlsx)</button>
          <button class="btn" type="button" id="f-export">${icon('download')}Export CSV</button>
          <button class="btn btn-danger" type="button" id="f-del-exported">${icon('trash')}Delete exported</button>` : ''}</div>
      </form>
    </div>
    <div id="list-area"></div><div id="list-pager"></div>`;

  const form = root.querySelector('#filters');
  const area = root.querySelector('#list-area');
  const pager = root.querySelector('#list-pager');

  function params() {
    const f = new FormData(form);
    const p = {
      q: (f.get('q') || '').trim(), status: f.get('status'), priority: f.get('priority'),
      categoryId: f.get('categoryId'), officerId: f.get('officerId'), from: f.get('from'), to: f.get('to'),
      sort: f.get('sort'), unassigned: f.get('unassigned') ? 'true' : ''
    };
    return p;
  }

  async function load() {
    area.innerHTML = skeletonRows(6);
    pager.innerHTML = '';
    try {
      const data = await get('/api/incidents' + query({ ...params(), page: state.page, size: state.size }));
      if (!data.items.length) {
        area.innerHTML = `<div class="card">${emptyState('No incidents found', emptyText || 'Try changing or clearing the filters.', 'inbox')}</div>`;
        return;
      }
      area.innerHTML = `<div class="table-wrap"><table class="table-stack"><thead><tr>
          <th>Reference</th><th>Category / location</th>${staff ? '<th>Reporter</th>' : ''}${admin ? '<th>Officer</th>' : ''}${staff ? '<th>Priority</th>' : ''}<th>Status</th><th>Reported</th>${admin ? '<th class="right">Actions</th>' : ''}
        </tr></thead><tbody>${incidentRows(data.items, { detailBase: DETAIL[role], showReporter: staff, showOfficer: admin, showPriority: staff, showAdminActions: admin })}</tbody></table></div>`;
      if (admin) {
        area.querySelectorAll('[data-del-inc]').forEach((b) => b.addEventListener('click', async () => {
          if (!(await confirmDialog({
            title: 'Delete exported incident',
            message: `Permanently delete ${b.dataset.ref}? Make sure you saved the exported Excel CSV file.`,
            confirmText: 'Delete',
            danger: true
          }))) return;
          try {
            await del(`/api/admin/incidents/${b.dataset.delInc}`);
            toast(`Deleted ${b.dataset.ref}.`, 'success');
            load();
          } catch (err) { toast(err.message, 'error'); }
        }));
      }
      renderPager(pager, data, (p) => { state.page = p; load(); window.scrollTo({ top: 0, behavior: 'smooth' }); });
    } catch (e) {
      area.innerHTML = `<div class="card">${errorState(e.message)}</div>`;
      area.querySelector('#retry').addEventListener('click', load);
    }
  }

  const reload = () => { state.page = 0; load(); };
  form.addEventListener('submit', (e) => e.preventDefault());
  form.querySelector('#f-q').addEventListener('input', debounce(reload));
  form.querySelectorAll('select, input[type=date], input[type=checkbox]').forEach((el) => el.addEventListener('change', reload));
  root.querySelector('#f-reset').addEventListener('click', () => { form.reset(); reload(); });

  const exportXlsxBtn = root.querySelector('#f-export-xlsx');
  if (exportXlsxBtn) {
    exportXlsxBtn.addEventListener('click', async () => {
      setLoading(exportXlsxBtn, true, 'Exporting...');
      try {
        await downloadFile('/api/admin/export/excel' + query(params()), 'ucsirs-system-export-' + new Date().toISOString().slice(0, 10) + '.xlsx');
        toast('Filtered Excel workbook (.xlsx) downloaded.', 'success');
      } catch (e) {
        toast(e.message, 'error');
      } finally {
        setLoading(exportXlsxBtn, false);
      }
    });
  }

  const exportBtn = root.querySelector('#f-export');
  if (exportBtn) {
    exportBtn.addEventListener('click', async () => {
      exportBtn.disabled = true;
      try {
        await downloadFile('/api/admin/incidents/export' + query(params()), 'ucsirs-incidents-' + new Date().toISOString().slice(0, 10) + '.csv');
        toast('CSV export downloaded. Exported incidents can now be deleted.', 'success');
        load();
      } catch (e) {
        toast(e.message, 'error');
      } finally {
        exportBtn.disabled = false;
      }
    });
  }

  const delExportedBtn = root.querySelector('#f-del-exported');
  if (delExportedBtn) {
    delExportedBtn.addEventListener('click', async () => {
      if (!(await confirmDialog({
        title: 'Delete exported incidents',
        message: 'Delete all incidents matching the current filter that have already been exported to Excel (CSV)? Unexported incidents will NOT be deleted.',
        confirmText: 'Delete exported',
        danger: true
      }))) return;
      delExportedBtn.disabled = true;
      try {
        const res = await del('/api/admin/incidents/exported' + query(params()));
        toast(res.deleted ? `Deleted ${res.deleted} exported incident(s).` : 'No exported incidents matched the current filter.', res.deleted ? 'success' : 'info');
        state.page = 0;
        load();
      } catch (e) {
        toast(e.message, 'error');
      } finally {
        delExportedBtn.disabled = false;
      }
    });
  }

  await load();
}
