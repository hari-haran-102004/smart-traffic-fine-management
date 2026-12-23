import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { el } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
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
} from '../components/ui.js';

const state = {
  search: '',
  status: 'ALL',
  overdueOnly: false,
  page: 1,
  pageSize: 10,
};

let tableArea = null;
let paginationArea = null;

async function loadFines() {
  tableArea.innerHTML = '';
  paginationArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading your issued fines…'));

  const params = new URLSearchParams({
    page: String(state.page),
    pageSize: String(state.pageSize),
    status: state.status,
  });
  if (state.search.trim()) params.set('search', state.search.trim());
  if (state.overdueOnly) params.set('overdueOnly', 'true');

  try {
    const data = await api.get(`/api/fines?${params.toString()}`);
    tableArea.innerHTML = '';
    const items = data.items || [];
    if (items.length === 0) {
      tableArea.appendChild(renderEmptyState('No fines found', 'No challans match your current filters.'));
      return;
    }

    const tbody = el('tbody', {});
    for (const f of items) {
      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, el('strong', {}, f.challanNumber)),
          el('td', {},
            el('div', { className: 'mono', style: 'font-weight: 700;' }, f.vehicleNumber),
            el('div', { className: 'form-hint' }, f.ownerName)
          ),
          el('td', {}, f.violationName),
          el('td', {}, formatDateTime(f.violationTime)),
          el('td', {}, formatDate(f.dueDate)),
          el('td', { className: 'text-right' }, el('strong', {}, formatCurrency(f.amount))),
          el('td', {}, renderFineStatusBadge(f)),
          el('td', {},
            el('button', {
              className: 'btn btn-secondary btn-sm',
              type: 'button',
              onClick: () => openFineDetailsModal(f),
            }, 'Details')
          )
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
  const user = await requireAuth(['OFFICER']);
  if (!user) return;

  const searchInput = el('input', {
    className: 'form-input',
    type: 'search',
    placeholder: 'Search challan, vehicle, location…',
    'aria-label': 'Search fines',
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

  const overdueBox = el('input', { type: 'checkbox', id: 'overdue-only' });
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
        el('h2', { className: 'card-title' }, 'Your Issued Fines'),
        el('p', {}, 'All traffic challans issued under your badge number.')
      ),
      el('a', { className: 'btn btn-primary', href: '/pages/officer-issue-fine.html' }, '+ Issue Fine')
    ),
    el('div', { className: 'toolbar' },
      el('div', { className: 'toolbar-filters' },
        searchInput,
        statusSelect,
        el('label', { className: 'checkbox-inline', for: 'overdue-only' }, overdueBox, 'Overdue only')
      )
    ),
    tableArea,
    paginationArea
  );

  renderAppShell({
    user,
    pageTitle: 'Issued Fines',
    activePath: '/pages/officer-fines.html',
    contentEl: content,
  });

  loadFines();
})();
