import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { openModal } from '../components/modal.js';
import {
  formatCurrency,
  formatDate,
  renderEmptyState,
  renderFineStatusBadge,
  renderLoadingState,
  showToast,
} from '../components/ui.js';

let listArea = null;

function normalizePlate(raw) {
  return (raw || '').replace(/[\s-]+/g, '').toUpperCase();
}

async function openVehicleFinesModal(vehicle) {
  const container = el('div', {}, renderLoadingState('Loading vehicle fines…'));
  openModal({
    title: `Fines for ${vehicle.vehicleNumber}`,
    bodyEl: container,
    footerButtons: [{ label: 'Close', className: 'btn-secondary' }],
  });

  try {
    const data = await api.get(`/api/vehicles/${vehicle.id}/fines`);
    const fines = data.items || [];
    container.innerHTML = '';
    if (fines.length === 0) {
      container.appendChild(renderEmptyState('No fines', 'This vehicle has a clean traffic record.'));
      return;
    }
    const tbody = el('tbody', {});
    for (const f of fines) {
      let action = null;
      if (f.status === 'PENDING') {
        action = el('a', { className: 'btn btn-primary btn-sm', href: `/pages/owner-payment.html?fineId=${encodeURIComponent(f.id)}` }, 'Pay');
      } else if (f.paymentId) {
        action = el('a', { className: 'btn btn-secondary btn-sm', href: `/pages/receipt.html?paymentId=${encodeURIComponent(f.paymentId)}` }, 'Receipt');
      }
      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, f.challanNumber),
          el('td', {}, f.violationName),
          el('td', {}, formatDate(f.dueDate)),
          el('td', { className: 'text-right' }, formatCurrency(f.amount)),
          el('td', {}, renderFineStatusBadge(f)),
          el('td', {}, action || '—')
        )
      );
    }
    container.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Challan #'),
              el('th', {}, 'Violation'),
              el('th', {}, 'Due'),
              el('th', { className: 'text-right' }, 'Amount'),
              el('th', {}, 'Status'),
              el('th', {}, 'Action')
            )
          ),
          tbody
        )
      )
    );
  } catch (err) {
    container.innerHTML = '';
    container.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load fines.'));
  }
}

async function loadVehicles() {
  listArea.innerHTML = '';
  listArea.appendChild(renderLoadingState('Loading your linked vehicles…'));
  try {
    const data = await api.get('/api/vehicles');
    const vehicles = data.items || [];
    listArea.innerHTML = '';
    if (vehicles.length === 0) {
      listArea.appendChild(
        renderEmptyState('No vehicles linked yet', 'Enter a vehicle number above to link it using your registered phone number.')
      );
      return;
    }

    const grid = el('div', { className: 'vehicle-grid' });
    for (const v of vehicles) {
      grid.appendChild(
        el('article', { className: 'card' },
          el('div', { className: 'card-header', style: 'margin-bottom: 0.75rem;' },
            el('span', { className: 'mono', style: 'font-size: 1.15rem; font-weight: 800; color: var(--navy);' }, v.vehicleNumber),
            el('span', { className: 'badge badge-info' }, v.vehicleType)
          ),
          el('dl', { className: 'detail-grid', style: 'grid-template-columns: 1fr 1fr; gap: 0.65rem;' },
            el('div', { className: 'detail-item' }, el('dt', {}, 'Model'), el('dd', {}, v.model)),
            el('div', { className: 'detail-item' }, el('dt', {}, 'Registered Phone'), el('dd', {}, v.ownerPhone))
          ),
          el('div', { className: 'quick-actions' },
            el('button', {
              className: 'btn btn-secondary btn-sm',
              type: 'button',
              onClick: () => openVehicleFinesModal(v),
            }, 'View Fines'),
            el('a', { className: 'btn btn-primary btn-sm', href: '/pages/owner-payment.html' }, 'Pay Fines')
          )
        )
      );
    }
    listArea.appendChild(grid);
  } catch (err) {
    listArea.innerHTML = '';
    listArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load vehicles.'));
  }
}

(async () => {
  const user = await requireAuth(['OWNER']);
  if (!user) return;

  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });
  const plateInput = el('input', {
    className: 'form-input mono',
    type: 'text',
    id: 'link-plate',
    placeholder: 'e.g. TN49CD5678',
    style: 'max-width: 260px;',
  });
  const linkBtn = el('button', { className: 'btn btn-primary', type: 'submit' }, 'Link Vehicle');

  const linkForm = el('form', {
    style: 'display: flex; flex-wrap: wrap; gap: 0.65rem; align-items: center;',
    onSubmit: async (e) => {
      e.preventDefault();
      clearAlert(alertBox);
      const plate = normalizePlate(plateInput.value);
      plateInput.value = plate;
      if (!/^[A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}$/.test(plate)) {
        showAlert(alertBox, 'Enter a valid vehicle number format (e.g. TN49CD5678).', 'error');
        return;
      }
      linkBtn.disabled = true;
      try {
        const res = await api.post('/api/vehicles/link', { vehicleNumber: plate });
        showAlert(alertBox, res.message || 'Vehicle linked successfully.', 'success');
        showToast(res.message || 'Vehicle linked.');
        plateInput.value = '';
        await loadVehicles();
      } catch (err) {
        showAlert(alertBox, err.message || 'Unable to link vehicle.', 'error');
      } finally {
        linkBtn.disabled = false;
      }
    },
  }, plateInput, linkBtn);

  const linkCard = el('section', { className: 'card', style: 'margin-bottom: 1.5rem;' },
    el('h2', { className: 'card-title', style: 'margin-bottom: 0.35rem;' }, 'Link a Vehicle'),
    el('p', { style: 'margin-bottom: 1rem;' },
      `For security, linking succeeds only if the vehicle's registered phone number matches your account phone (${user.phone}).`
    ),
    alertBox,
    linkForm
  );

  listArea = el('div', {});
  const listCard = el('section', { className: 'card' },
    el('h2', { className: 'card-title', style: 'margin-bottom: 1rem;' }, 'Your Linked Vehicles'),
    listArea
  );

  renderAppShell({
    user,
    pageTitle: 'My Vehicles',
    activePath: '/pages/owner-vehicles.html',
    contentEl: el('div', {}, linkCard, listCard),
  });

  loadVehicles();
})();
