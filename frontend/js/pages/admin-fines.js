import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { setFieldError } from '../core/validate.js';
import { renderAppShell } from '../components/sidebar.js';
import { openModal } from '../components/modal.js';
import { openFineDetailsModal } from '../components/fine-details.js';
import {
  debounce,
  formatCurrency,
  formatDate,
  formatDateTime,
  renderEmptyState,
  renderFineStatusBadge,
  renderLoadingState,
  renderPagination,
  showToast,
} from '../components/ui.js';

const state = {
  search: '',
  status: 'ALL',
  overdueOnly: false,
  violationTypeId: '',
  from: '',
  to: '',
  page: 1,
  pageSize: 10,
};

let tableArea = null;
let paginationArea = null;

function openCancelModal(fine) {
  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });
  const reasonInput = el('textarea', {
    className: 'form-textarea',
    id: 'cancel-reason',
    rows: '3',
    placeholder: 'State the reason for cancelling this challan (required)…',
  });
  const reasonErr = el('div', { className: 'field-error' });

  const body = el('div', {},
    alertBox,
    el('p', { style: 'margin-bottom: 0.9rem;' },
      `Cancel challan ${fine.challanNumber} for ${fine.vehicleNumber} (${formatCurrency(fine.amount)})? This cannot be undone.`
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'cancel-reason' }, 'Cancellation Reason'),
      reasonInput,
      reasonErr
    )
  );

  openModal({
    title: 'Cancel Pending Fine',
    bodyEl: body,
    footerButtons: [
      { label: 'Keep Fine', className: 'btn-secondary' },
      {
        label: 'Confirm Cancel',
        className: 'btn-danger',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          const msg = reasonInput.value.trim() ? '' : 'A cancellation reason is required.';
          if (!setFieldError(reasonInput, reasonErr, msg)) return;
          button.disabled = true;
          try {
            const res = await api.patch(`/api/fines/${fine.id}/cancel`, {
              cancelReason: reasonInput.value.trim(),
            });
            showToast(res.message || 'Fine cancelled.');
            close();
            loadFines();
          } catch (err) {
            showAlert(alertBox, err.message || 'Unable to cancel fine.', 'error');
            button.disabled = false;
          }
        },
      },
    ],
  });
}

async function loadFines() {
  tableArea.innerHTML = '';
  paginationArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading all fines…'));

  const params = new URLSearchParams({
    page: String(state.page),
    pageSize: String(state.pageSize),
    status: state.status,
  });
  if (state.search.trim()) params.set('search', state.search.trim());
  if (state.overdueOnly) params.set('overdueOnly', 'true');
  if (state.violationTypeId) params.set('violationTypeId', state.violationTypeId);
  if (state.from) params.set('from', state.from);
  if (state.to) params.set('to', state.to);

  try {
    const data = await api.get(`/api/fines?${params.toString()}`);
    tableArea.innerHTML = '';
    const items = data.items || [];
    if (items.length === 0) {
      tableArea.appendChild(renderEmptyState('No fines found', 'Try adjusting your search or filter criteria.'));
      return;
    }

    const tbody = el('tbody', {});
    for (const f of items) {
      const actions = el('div', { className: 'table-actions' },
        el('button', {
          className: 'btn btn-secondary btn-sm',
          type: 'button',
          onClick: () => openFineDetailsModal(f),
        }, 'Details'),
        f.status === 'PENDING'
          ? el('button', {
              className: 'btn btn-danger btn-sm',
              type: 'button',
              onClick: () => openCancelModal(f),
            }, 'Cancel')
          : null
      );

      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, el('strong', {}, f.challanNumber)),
          el('td', {},
            el('div', { className: 'mono', style: 'font-weight: 700;' }, f.vehicleNumber),
            el('div', { className: 'form-hint' }, f.ownerName)
          ),
          el('td', {}, f.violationName),
          el('td', {}, f.officerBadge ? `${f.officerName} (${f.officerBadge})` : f.officerName),
          el('td', {}, formatDateTime(f.violationTime)),
          el('td', {}, formatDate(f.dueDate)),
          el('td', { className: 'text-right' }, el('strong', {}, formatCurrency(f.amount))),
          el('td', {}, renderFineStatusBadge(f)),
          el('td', {}, actions)
        )
      );
    }

    tableArea.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Challan #'),
              el('th', {}, 'Vehicle'),
              el('th', {}, 'Violation'),
              el('th', {}, 'Officer'),
              el('th', {}, 'Violation Time'),
              el('th', {}, 'Due Date'),
              el('th', { className: 'text-right' }, 'Amount'),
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
        onPageChange: (next) => {
          state.page = next;
          loadFines();
        },
      })
    );
  } catch (err) {
    tableArea.innerHTML = '';
    tableArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load fines.'));
  }
}

(async () => {
  const user = await requireAuth(['ADMIN']);
  if (!user) return;

  let violations = [];
  try {
    const vtRes = await api.get('/api/violation-types?active=all&pageSize=100');
    violations = vtRes.items || [];
  } catch {
    violations = [];
  }

  const searchInput = el('input', {
    className: 'form-input',
    type: 'search',
    placeholder: 'Search challan, vehicle, owner, officer…',
    'aria-label': 'Search all fines',
  });
  searchInput.addEventListener('input', debounce(() => {
    state.search = searchInput.value;
    state.page = 1;
    loadFines();
  }, 250));

  const statusSelect = el('select', { className: 'form-select', 'aria-label': 'Filter by status' },
    el('option', { value: 'ALL' }, 'All Statuses'),
    el('option', { value: 'PENDING' }, 'Pending'),
    el('option', { value: 'PAID' }, 'Paid'),
    el('option', { value: 'CANCELLED' }, 'Cancelled')
  );
  statusSelect.addEventListener('change', () => {
    state.status = statusSelect.value;
    state.page = 1;
    loadFines();
  });

  const vtSelect = el('select', { className: 'form-select', 'aria-label': 'Filter by violation type' },
    el('option', { value: '' }, 'All Violations'),
    ...violations.map((v) => el('option', { value: String(v.id) }, v.name))
  );
  vtSelect.addEventListener('change', () => {
    state.violationTypeId = vtSelect.value;
    state.page = 1;
    loadFines();
  });

  const fromInput = el('input', { className: 'form-input', type: 'date', 'aria-label': 'From date', style: 'width: auto;' });
  const toInput = el('input', { className: 'form-input', type: 'date', 'aria-label': 'To date', style: 'width: auto;' });
  fromInput.addEventListener('change', () => { state.from = fromInput.value; state.page = 1; loadFines(); });
  toInput.addEventListener('change', () => { state.to = toInput.value; state.page = 1; loadFines(); });

  const overdueBox = el('input', { type: 'checkbox', id: 'admin-overdue-only' });
  overdueBox.addEventListener('change', () => {
    state.overdueOnly = overdueBox.checked;
    state.page = 1;
    loadFines();
  });

  tableArea = el('div', {});
  paginationArea = el('div', {});

  const content = el('section', { className: 'card' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'All Traffic Fines'),
        el('p', {}, 'Search, filter, inspect details, and cancel pending challans with an audit reason.')
      )
    ),
    el('div', { className: 'toolbar' },
      el('div', { className: 'toolbar-filters' },
        searchInput,
        statusSelect,
        vtSelect,
        fromInput,
        toInput,
        el('label', { className: 'checkbox-inline', for: 'admin-overdue-only' }, overdueBox, 'Overdue only')
      )
    ),
    tableArea,
    paginationArea
  );

  renderAppShell({
    user,
    pageTitle: 'All Fines',
    activePath: '/pages/admin-fines.html',
    contentEl: content,
  });

  loadFines();
})();
