import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { setFieldError } from '../core/validate.js';
import { renderAppShell } from '../components/sidebar.js';
import { confirmDialog, openModal } from '../components/modal.js';
import {
  debounce,
  formatCurrency,
  renderEmptyState,
  renderLoadingState,
  renderPagination,
  showToast,
} from '../components/ui.js';

const state = {
  search: '',
  activeFilter: 'all',
  page: 1,
  pageSize: 10,
};

let tableArea = null;
let paginationArea = null;

async function loadViolations() {
  tableArea.innerHTML = '';
  paginationArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading violation types…'));

  const params = new URLSearchParams({
    page: String(state.page),
    pageSize: String(state.pageSize),
    active: state.activeFilter,
  });
  if (state.search.trim()) params.set('search', state.search.trim());

  try {
    const data = await api.get(`/api/violation-types?${params.toString()}`);
    tableArea.innerHTML = '';
    const items = data.items || [];
    if (items.length === 0) {
      tableArea.appendChild(
        renderEmptyState('No violation types found', 'Try changing your search filter or add a new violation type.')
      );
      return;
    }

    const tbody = el('tbody', {});
    for (const vt of items) {
      const statusBadge = vt.active
        ? el('span', { className: 'badge badge-success' }, 'Active')
        : el('span', { className: 'badge badge-neutral' }, 'Inactive');

      const editBtn = el('button', {
        className: 'btn btn-secondary btn-sm',
        type: 'button',
        onClick: () => openViolationModal(vt),
      }, 'Edit');

      const toggleBtn = el('button', {
        className: `btn btn-sm ${vt.active ? 'btn-danger' : 'btn-secondary'}`,
        type: 'button',
        onClick: () => handleToggleStatus(vt),
      }, vt.active ? 'Deactivate' : 'Reactivate');

      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, vt.code),
          el('td', {}, el('strong', {}, vt.name)),
          el('td', {}, vt.description || '—'),
          el('td', { className: 'text-right' }, el('strong', {}, formatCurrency(vt.fineAmount))),
          el('td', {}, statusBadge),
          el('td', {}, el('div', { className: 'table-actions' }, editBtn, toggleBtn))
        )
      );
    }

    tableArea.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Code'),
              el('th', {}, 'Name'),
              el('th', {}, 'Description'),
              el('th', { className: 'text-right' }, 'Standard Fine'),
              el('th', {}, 'Status'),
              el('th', {}, 'Actions')
            )
          ),
          tbody
        )
      )
    );

    paginationArea.appendChild(
      renderPagination({
        page: data.page,
        pageSize: data.pageSize,
        totalItems: data.totalItems,
        totalPages: data.totalPages,
        onPageChange: (nextPage) => {
          state.page = nextPage;
          loadViolations();
        },
      })
    );
  } catch (err) {
    tableArea.innerHTML = '';
    tableArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load violation types.'));
  }
}

async function handleToggleStatus(vt) {
  const nextActive = !vt.active;
  const confirmed = await confirmDialog({
    title: nextActive ? 'Reactivate Violation Type?' : 'Deactivate Violation Type?',
    message: nextActive
      ? `Make "${vt.name}" (${vt.code}) available again for issuing new fines?`
      : `Deactivate "${vt.name}" (${vt.code})? Officers will not be able to issue new fines under it, while historical fines remain intact.`,
    confirmLabel: nextActive ? 'Reactivate' : 'Deactivate',
    confirmClass: nextActive ? 'btn-primary' : 'btn-danger',
  });
  if (!confirmed) return;

  try {
    const data = await api.patch(`/api/violation-types/${vt.id}/status`, { active: nextActive });
    showToast(data.message || 'Status updated.');
    loadViolations();
  } catch (err) {
    showToast(err.message || 'Failed to update status.', 'error');
  }
}

function openViolationModal(existing = null) {
  const isEdit = Boolean(existing);
  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });

  const codeInput = el('input', { className: 'form-input mono', type: 'text', id: 'vt-code', value: existing?.code || '', placeholder: 'e.g. TINTED_GLASS' });
  const codeErr = el('div', { className: 'field-error' });

  const nameInput = el('input', { className: 'form-input', type: 'text', id: 'vt-name', value: existing?.name || '', placeholder: 'e.g. Illegal Tinted Glass' });
  const nameErr = el('div', { className: 'field-error' });

  const descInput = el('textarea', { className: 'form-textarea', id: 'vt-desc', rows: '3', placeholder: 'Optional description of the violation' }, existing?.description || '');
  const descErr = el('div', { className: 'field-error' });

  const amtInput = el('input', { className: 'form-input', type: 'number', id: 'vt-amt', min: '1', step: '0.01', value: existing?.fineAmount ?? '', placeholder: 'e.g. 750.00' });
  const amtErr = el('div', { className: 'field-error' });

  const form = el('form', { novalidate: 'novalidate' },
    alertBox,
    isEdit ? el('div', { className: 'alert alert-info' }, 'Price updates apply only to future challans. Existing issued fines keep their original amount.') : null,
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'vt-code' }, 'Violation Code'),
      codeInput,
      el('div', { className: 'form-hint' }, 'Letters, numbers, and underscores only (auto-uppercased).'),
      codeErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'vt-name' }, 'Violation Name'),
      nameInput, nameErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'vt-desc' }, 'Description'),
      descInput, descErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'vt-amt' }, 'Standard Fine Amount (₹)'),
      amtInput, amtErr
    )
  );

  openModal({
    title: isEdit ? 'Edit Violation Type' : 'Add Violation Type',
    bodyEl: form,
    footerButtons: [
      { label: 'Cancel', className: 'btn-secondary' },
      {
        label: isEdit ? 'Save Changes' : 'Create Violation',
        className: 'btn-primary',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          const codeVal = codeInput.value.trim().toUpperCase().replace(/[\s-]+/g, '_');
          const codeMsg = /^[A-Z0-9_]{2,40}$/.test(codeVal) ? '' : 'Code must be 2–40 chars (A–Z, 0–9, _).';
          const nameMsg = nameInput.value.trim() ? '' : 'Violation name is required.';
          const amtNum = Number(amtInput.value);
          const amtMsg = (!amtInput.value || !Number.isFinite(amtNum) || amtNum <= 0)
            ? 'Enter a fine amount greater than 0.'
            : (amtNum > 1000000 ? 'Fine amount must not exceed 1,000,000.' : '');

          const okCode = setFieldError(codeInput, codeErr, codeMsg);
          const okName = setFieldError(nameInput, nameErr, nameMsg);
          const okAmt = setFieldError(amtInput, amtErr, amtMsg);
          if (!okCode || !okName || !okAmt) return;

          button.disabled = true;
          try {
            const payload = {
              code: codeVal,
              name: nameInput.value.trim(),
              description: descInput.value.trim(),
              fineAmount: amtInput.value.trim(),
            };
            const res = isEdit
              ? await api.put(`/api/violation-types/${existing.id}`, payload)
              : await api.post('/api/violation-types', payload);
            showToast(res.message || 'Saved successfully.');
            close();
            loadViolations();
          } catch (err) {
            showAlert(alertBox, err.message || 'Unable to save violation type.', 'error');
            button.disabled = false;
          }
        },
      },
    ],
  });
}

(async () => {
  const user = await requireAuth(['ADMIN']);
  if (!user) return;

  const searchInput = el('input', {
    className: 'form-input',
    type: 'search',
    placeholder: 'Search code, name or description…',
    'aria-label': 'Search violation types',
  });
  searchInput.addEventListener('input', debounce(() => {
    state.search = searchInput.value;
    state.page = 1;
    loadViolations();
  }, 250));

  const statusSelect = el('select', { className: 'form-select', 'aria-label': 'Filter by status' },
    el('option', { value: 'all' }, 'All Statuses'),
    el('option', { value: 'true' }, 'Active Only'),
    el('option', { value: 'false' }, 'Inactive Only')
  );
  statusSelect.addEventListener('change', () => {
    state.activeFilter = statusSelect.value;
    state.page = 1;
    loadViolations();
  });

  const addBtn = el('button', {
    className: 'btn btn-primary',
    type: 'button',
    onClick: () => openViolationModal(null),
  }, '+ Add Violation Type');

  tableArea = el('div', {});
  paginationArea = el('div', {});

  const content = el('section', { className: 'card' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'Violation Types & Fine Rates'),
        el('p', {}, 'Manage standardized penalties. Updating a fee never changes amounts on already issued fines.')
      )
    ),
    el('div', { className: 'toolbar' },
      el('div', { className: 'toolbar-filters' }, searchInput, statusSelect),
      addBtn
    ),
    tableArea,
    paginationArea
  );

  renderAppShell({
    user,
    pageTitle: 'Violation Types',
    activePath: '/pages/admin-violations.html',
    contentEl: content,
  });

  loadViolations();
})();
