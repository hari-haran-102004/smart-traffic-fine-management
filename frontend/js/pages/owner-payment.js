import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { openModal } from '../components/modal.js';
import { openFineDetailsModal } from '../components/fine-details.js';
import {
  createEvidenceImage,
  debounce,
  formatCurrency,
  formatDate,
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
  page: 1,
  pageSize: 10,
};

let tableArea = null;
let paginationArea = null;

function openSimulatedPaymentModal(fine) {
  let selectedMethod = 'UPI';
  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });
  const methodButtons = [];

  const methods = [
    { key: 'UPI', label: 'UPI (Simulated)' },
    { key: 'CARD', label: 'Card (Simulated)' },
    { key: 'NETBANKING', label: 'NetBanking' },
  ];

  const methodGrid = el('div', { className: 'method-grid', role: 'radiogroup', 'aria-label': 'Payment method' });
  for (const m of methods) {
    const btn = el('button', {
      type: 'button',
      className: `method-option${m.key === selectedMethod ? ' selected' : ''}`,
      onClick: () => {
        selectedMethod = m.key;
        for (const item of methodButtons) {
          item.btn.classList.toggle('selected', item.key === selectedMethod);
        }
      },
    }, m.label);
    methodButtons.push({ key: m.key, btn });
    methodGrid.appendChild(btn);
  }

  const body = el('div', {},
    el('div', { className: 'alert alert-warning' },
      'SIMULATED PAYMENT: This is a college project demo. Do NOT enter real card numbers, CVVs, PINs, or bank passwords.'
    ),
    alertBox,
    el('dl', { className: 'detail-grid', style: 'margin-bottom: 1rem;' },
      el('div', { className: 'detail-item' }, el('dt', {}, 'Challan #'), el('dd', { className: 'mono' }, fine.challanNumber)),
      el('div', { className: 'detail-item' }, el('dt', {}, 'Vehicle'), el('dd', { className: 'mono' }, fine.vehicleNumber)),
      el('div', { className: 'detail-item' }, el('dt', {}, 'Violation'), el('dd', {}, fine.violationName)),
      el('div', { className: 'detail-item' }, el('dt', {}, 'Due Date'), el('dd', {}, formatDate(fine.dueDate)))
    ),
    fine.evidenceUrl
      ? el('div', { style: 'margin-bottom: 1rem; background: #0f172a; border-radius: var(--radius-sm); overflow: hidden; text-align: center;' },
          createEvidenceImage(
            fine.evidenceUrl,
            `Evidence for ${fine.challanNumber}`,
            'width: 100%; max-height: 180px; object-fit: contain; display: block;',
            false
          )
        )
      : null,
    el('div', { className: 'form-label' }, 'Select Simulated Payment Method'),
    methodGrid,
    el('div', { className: 'locked-amount', style: 'display: flex; justify-content: space-between; align-items: center;' },
      el('span', { style: 'font-size: 0.9rem; font-weight: 600;' }, 'Amount Payable'),
      el('span', {}, formatCurrency(fine.amount))
    )
  );

  openModal({
    title: 'Confirm Simulated Payment',
    bodyEl: body,
    footerButtons: [
      { label: 'Cancel', className: 'btn-secondary' },
      {
        label: `Confirm & Pay ${formatCurrency(fine.amount)}`,
        className: 'btn-primary',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          button.disabled = true;
          button.textContent = 'Processing…';
          try {
            const res = await api.post('/api/payments', {
              fineId: fine.id,
              method: selectedMethod,
            });
            showToast(res.message || 'Simulated payment completed!');
            close();
            window.location.href = `/pages/receipt.html?paymentId=${encodeURIComponent(res.receipt.paymentId)}`;
          } catch (err) {
            showAlert(alertBox, err.message || 'Payment failed.', 'error');
            button.disabled = false;
            button.textContent = `Confirm & Pay ${formatCurrency(fine.amount)}`;
          }
        },
      },
    ],
  });
}

async function loadFines() {
  tableArea.innerHTML = '';
  paginationArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading your fines…'));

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
      tableArea.appendChild(
        renderEmptyState('No fines found', 'No challans match your filters for your linked vehicles.')
      );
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
              className: 'btn btn-primary btn-sm',
              type: 'button',
              onClick: () => openSimulatedPaymentModal(f),
            }, 'Pay Now')
          : null,
        f.paymentId
          ? el('a', {
              className: 'btn btn-secondary btn-sm',
              href: `/pages/receipt.html?paymentId=${encodeURIComponent(f.paymentId)}`,
            }, 'Receipt')
          : null
      );

      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' },
            el('strong', {}, f.challanNumber),
            f.evidenceUrl ? el('div', { className: 'form-hint' }, 'Photo attached') : null
          ),
          el('td', { className: 'mono' }, f.vehicleNumber),
          el('td', {}, f.violationName),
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
  const user = await requireAuth(['OWNER']);
  if (!user) return;

  const searchInput = el('input', {
    className: 'form-input',
    type: 'search',
    placeholder: 'Search challan, vehicle or violation…',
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

  const overdueBox = el('input', { type: 'checkbox', id: 'owner-overdue-only' });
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
        el('h2', { className: 'card-title' }, 'Your Fines & Payments'),
        el('p', {}, 'View challans for your linked vehicles, complete simulated payments, and print receipts.')
      ),
      el('a', { className: 'btn btn-secondary', href: '/pages/owner-vehicles.html' }, 'Manage Vehicles')
    ),
    el('div', { className: 'alert alert-info' },
      'Payments are strictly simulated for demonstration purposes — no real financial details are ever collected.'
    ),
    el('div', { className: 'toolbar' },
      el('div', { className: 'toolbar-filters' },
        searchInput,
        statusSelect,
        el('label', { className: 'checkbox-inline', for: 'owner-overdue-only' }, overdueBox, 'Overdue only')
      )
    ),
    tableArea,
    paginationArea
  );

  renderAppShell({
    user,
    pageTitle: 'Fines & Payments',
    activePath: '/pages/owner-payment.html',
    contentEl: content,
  });

  await loadFines();

  // If linked directly via ?fineId=..., open the simulated payment dialog automatically
  const fineIdParam = new URLSearchParams(window.location.search).get('fineId');
  if (fineIdParam && /^\d+$/.test(fineIdParam)) {
    try {
      const res = await api.get(`/api/fines/${fineIdParam}`);
      if (res.fine && res.fine.status === 'PENDING') {
        openSimulatedPaymentModal(res.fine);
      } else if (res.fine && res.fine.paymentId) {
        window.location.replace(`/pages/receipt.html?paymentId=${encodeURIComponent(res.fine.paymentId)}`);
      }
    } catch (err) {
      showToast(err.message || 'Unable to open selected fine.', 'error');
    }
  }
})();
