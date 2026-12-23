import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { normalizePhone, setFieldError, validatePhone } from '../core/validate.js';
import { renderAppShell } from '../components/sidebar.js';
import { openFineDetailsModal } from '../components/fine-details.js';
import {
  formatCurrency,
  formatDate,
  formatDateTime,
  renderEmptyState,
  renderFineStatusBadge,
  showToast,
} from '../components/ui.js';

let selectedVehicle = null;
let violationTypes = [];

function normalizePlate(raw) {
  return (raw || '').replace(/[\s-]+/g, '').toUpperCase();
}

function toLocalDateTimeInput(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function addDaysFormatted(days) {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return d.toLocaleDateString('en-IN');
}

(async () => {
  const user = await requireAuth(['OFFICER']);
  if (!user) return;

  try {
    const vtRes = await api.get('/api/violation-types?pageSize=100');
    violationTypes = vtRes.items || [];
  } catch {
    violationTypes = [];
  }

  const root = el('div', {});

  // Result confirmation banner after issuing a fine
  const issuedBanner = el('div', { className: 'card hidden', style: 'margin-bottom: 1.5rem; border-color: var(--success-border); background: #f0fdf4;' });

  // Step 1: Vehicle search
  const searchAlert = el('div', { className: 'alert hidden', role: 'alert' });
  const plateInput = el('input', {
    className: 'form-input mono',
    type: 'text',
    id: 'lookup-plate',
    placeholder: 'e.g. TN49AB1234',
    style: 'max-width: 260px;',
  });
  const searchBtn = el('button', { className: 'btn btn-primary', type: 'submit' }, 'Search Vehicle');
  const openRegBtn = el('button', {
    className: 'btn btn-secondary',
    type: 'button',
    onClick: () => showRegisterForm(normalizePlate(plateInput.value)),
  }, '+ Register New Vehicle');

  const searchForm = el('form', {
    style: 'display: flex; flex-wrap: wrap; gap: 0.65rem; align-items: center;',
    onSubmit: async (e) => {
      e.preventDefault();
      await lookupVehicle();
    },
  }, plateInput, searchBtn, openRegBtn);

  const vehiclePanel = el('div', { style: 'margin-top: 1.25rem;' });
  const registerPanel = el('div', { className: 'hidden', style: 'margin-top: 1.25rem; padding-top: 1.25rem; border-top: 1px solid var(--border);' });

  const step1Card = el('section', { className: 'card', style: 'margin-bottom: 1.5rem;' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, '1. Search or Register Vehicle'),
        el('p', {}, 'Look up the vehicle number to view prior fines before issuing a new challan.')
      )
    ),
    searchAlert,
    searchForm,
    vehiclePanel,
    registerPanel
  );

  // Step 2: Issue Fine Form
  const issueAlert = el('div', { className: 'alert hidden', role: 'alert' });
  const vtSelect = el('select', { className: 'form-select', id: 'fine-vt' },
    el('option', { value: '' }, 'Select violation type…'),
    ...violationTypes.map((vt) =>
      el('option', { value: String(vt.id) }, `${vt.name} (${vt.code}) — ${formatCurrency(vt.fineAmount)}`)
    )
  );
  const vtErr = el('div', { className: 'field-error' });
  const lockedAmtBox = el('div', { className: 'locked-amount' }, '₹0.00');
  const locInput = el('input', { className: 'form-input', type: 'text', id: 'fine-loc', placeholder: 'e.g. Anna Salai Signal, Chennai' });
  const locErr = el('div', { className: 'field-error' });
  const nowStr = toLocalDateTimeInput(new Date());
  const timeInput = el('input', { className: 'form-input', type: 'datetime-local', id: 'fine-time', value: nowStr, max: nowStr });
  const timeErr = el('div', { className: 'field-error' });
  const issueSubmitBtn = el('button', { className: 'btn btn-primary btn-lg', type: 'submit' }, 'Issue Challan');

  vtSelect.addEventListener('change', () => {
    const found = violationTypes.find((v) => String(v.id) === vtSelect.value);
    lockedAmtBox.textContent = found ? formatCurrency(found.fineAmount) : '₹0.00';
  });

  const issueForm = el('form', { novalidate: 'novalidate' },
    issueAlert,
    el('div', { className: 'form-grid-2' },
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'fine-vt' }, 'Violation Type'),
        vtSelect, vtErr
      ),
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label' }, 'Locked Fine Amount (server-verified)'),
        lockedAmtBox,
        el('div', { className: 'form-hint' }, `Due date will be set to ${addDaysFormatted(30)} (30 days from today).`)
      )
    ),
    el('div', { className: 'form-grid-2' },
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'fine-loc' }, 'Violation Location'),
        locInput, locErr
      ),
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'fine-time' }, 'Violation Date & Time'),
        timeInput,
        el('div', { className: 'form-hint' }, 'Future dates and times are blocked.'),
        timeErr
      )
    ),
    issueSubmitBtn
  );

  const step2Card = el('section', { className: 'card hidden', id: 'step2-card' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, '2. Issue Traffic Fine'),
        el('p', { id: 'step2-subtitle' }, '')
      )
    ),
    issueForm
  );

  issueForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!selectedVehicle) return;
    clearAlert(issueAlert);

    const okVt = setFieldError(vtSelect, vtErr, vtSelect.value ? '' : 'Please select a violation type.');
    const okLoc = setFieldError(locInput, locErr, locInput.value.trim() ? '' : 'Violation location is required.');
    let timeMsg = '';
    if (!timeInput.value) {
      timeMsg = 'Violation date and time are required.';
    } else if (new Date(timeInput.value).getTime() > Date.now() + 60000) {
      timeMsg = 'Violation date and time cannot be in the future.';
    }
    const okTime = setFieldError(timeInput, timeErr, timeMsg);
    if (!okVt || !okLoc || !okTime) return;

    issueSubmitBtn.disabled = true;
    issueSubmitBtn.textContent = 'Issuing…';
    try {
      const res = await api.post('/api/fines', {
        vehicleId: selectedVehicle.id,
        violationTypeId: Number(vtSelect.value),
        location: locInput.value.trim(),
        violationTime: timeInput.value,
      });
      const fine = res.fine;
      showToast(res.message || 'Challan issued successfully.');

      issuedBanner.innerHTML = '';
      issuedBanner.append(
        el('div', { style: 'display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 1rem;' },
          el('div', {},
            el('h2', { className: 'card-title', style: 'color: #166534;' }, `Challan Issued: ${fine.challanNumber}`),
            el('p', {}, `${fine.vehicleNumber} · ${fine.violationName} · ${formatCurrency(fine.amount)} · Due ${formatDate(fine.dueDate)}`)
          ),
          el('div', { className: 'quick-actions', style: 'margin-top: 0;' },
            el('a', { className: 'btn btn-secondary', href: '/pages/officer-fines.html' }, 'View Issued Fines'),
            el('button', {
              className: 'btn btn-primary',
              type: 'button',
              onClick: () => {
                issuedBanner.classList.add('hidden');
                vtSelect.value = '';
                lockedAmtBox.textContent = '₹0.00';
                locInput.value = '';
                const freshNow = toLocalDateTimeInput(new Date());
                timeInput.value = freshNow;
                timeInput.max = freshNow;
                lookupVehicle();
              },
            }, 'Issue Another')
          )
        )
      );
      issuedBanner.classList.remove('hidden');
      await lookupVehicle();
    } catch (err) {
      showAlert(issueAlert, err.message || 'Unable to issue fine.', 'error');
    } finally {
      issueSubmitBtn.disabled = false;
      issueSubmitBtn.textContent = 'Issue Challan';
    }
  });

  async function lookupVehicle() {
    clearAlert(searchAlert);
    clearAlert(issueAlert);
    registerPanel.classList.add('hidden');
    const plate = normalizePlate(plateInput.value);
    plateInput.value = plate;

    if (!/^[A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}$/.test(plate)) {
      showAlert(searchAlert, 'Enter a valid vehicle number format (e.g. TN49AB1234).', 'error');
      return;
    }

    searchBtn.disabled = true;
    try {
      const data = await api.get(`/api/vehicles/lookup?vehicleNumber=${encodeURIComponent(plate)}`);
      selectedVehicle = data.vehicle;
      renderVehicleAndHistory(data.vehicle, data.fines || []);
      document.getElementById('step2-subtitle').textContent =
        `Issuing challan for ${selectedVehicle.vehicleNumber} (${selectedVehicle.ownerName} · ${selectedVehicle.vehicleType})`;
      step2Card.classList.remove('hidden');
    } catch (err) {
      selectedVehicle = null;
      vehiclePanel.innerHTML = '';
      step2Card.classList.add('hidden');
      if (err.status === 404) {
        showAlert(searchAlert, `${err.message} You can register it below.`, 'warning');
        showRegisterForm(plate);
      } else {
        showAlert(searchAlert, err.message || 'Lookup failed.', 'error');
      }
    } finally {
      searchBtn.disabled = false;
    }
  }

  function renderVehicleAndHistory(vehicle, fines) {
    vehiclePanel.innerHTML = '';
    const info = el('div', { style: 'padding: 1rem; background: var(--surface-subtle); border: 1px solid var(--border); border-radius: var(--radius-sm); margin-bottom: 1rem;' },
      el('dl', { className: 'detail-grid' },
        el('div', { className: 'detail-item' }, el('dt', {}, 'Vehicle Number'), el('dd', { className: 'mono' }, vehicle.vehicleNumber)),
        el('div', { className: 'detail-item' }, el('dt', {}, 'Owner Name'), el('dd', {}, vehicle.ownerName)),
        el('div', { className: 'detail-item' }, el('dt', {}, 'Owner Phone'), el('dd', {}, vehicle.ownerPhone)),
        el('div', { className: 'detail-item' }, el('dt', {}, 'Type & Model'), el('dd', {}, `${vehicle.vehicleType} — ${vehicle.model}`))
      )
    );
    vehiclePanel.appendChild(info);

    const historyHeader = el('h3', { style: 'font-size: 0.98rem; margin-bottom: 0.6rem;' }, `Past Fines (${fines.length})`);
    vehiclePanel.appendChild(historyHeader);

    if (fines.length === 0) {
      vehiclePanel.appendChild(renderEmptyState('Clean record', 'No previous fines recorded for this vehicle.'));
      return;
    }

    const tbody = el('tbody', {});
    for (const f of fines) {
      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, f.challanNumber),
          el('td', {}, f.violationName),
          el('td', {}, formatDateTime(f.violationTime)),
          el('td', { className: 'text-right' }, formatCurrency(f.amount)),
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

    vehiclePanel.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Challan #'),
              el('th', {}, 'Violation'),
              el('th', {}, 'Date'),
              el('th', { className: 'text-right' }, 'Amount'),
              el('th', {}, 'Status'),
              el('th', {}, 'Action')
            )
          ),
          tbody
        )
      )
    );
  }

  function showRegisterForm(prefillPlate = '') {
    registerPanel.innerHTML = '';
    const regAlert = el('div', { className: 'alert hidden', role: 'alert' });
    const regPlate = el('input', { className: 'form-input mono', type: 'text', id: 'reg-plate', value: prefillPlate, placeholder: 'TN49XY1234' });
    const regPlateErr = el('div', { className: 'field-error' });
    const regOwner = el('input', { className: 'form-input', type: 'text', id: 'reg-owner', placeholder: 'Owner full name' });
    const regOwnerErr = el('div', { className: 'field-error' });
    const regPhone = el('input', { className: 'form-input', type: 'tel', id: 'reg-phone', placeholder: '10-digit mobile number' });
    const regPhoneErr = el('div', { className: 'field-error' });
    const regType = el('select', { className: 'form-select', id: 'reg-type' },
      el('option', { value: 'Two-Wheeler' }, 'Two-Wheeler'),
      el('option', { value: 'Car' }, 'Car'),
      el('option', { value: 'Auto-Rickshaw' }, 'Auto-Rickshaw'),
      el('option', { value: 'Commercial' }, 'Commercial'),
      el('option', { value: 'Heavy Vehicle' }, 'Heavy Vehicle')
    );
    const regModel = el('input', { className: 'form-input', type: 'text', id: 'reg-model', placeholder: 'e.g. Honda City / Activa' });
    const regModelErr = el('div', { className: 'field-error' });
    const regSubmit = el('button', { className: 'btn btn-primary', type: 'submit' }, 'Register & Select Vehicle');

    const regForm = el('form', { novalidate: 'novalidate' },
      el('h3', { style: 'font-size: 1rem; margin-bottom: 0.75rem;' }, 'Register New Vehicle'),
      regAlert,
      el('div', { className: 'form-grid-2' },
        el('div', { className: 'form-group' }, el('label', { className: 'form-label', for: 'reg-plate' }, 'Vehicle Number'), regPlate, regPlateErr),
        el('div', { className: 'form-group' }, el('label', { className: 'form-label', for: 'reg-type' }, 'Vehicle Type'), regType)
      ),
      el('div', { className: 'form-grid-2' },
        el('div', { className: 'form-group' }, el('label', { className: 'form-label', for: 'reg-owner' }, 'Owner Name'), regOwner, regOwnerErr),
        el('div', { className: 'form-group' }, el('label', { className: 'form-label', for: 'reg-phone' }, 'Owner Phone (10 digits)'), regPhone, regPhoneErr)
      ),
      el('div', { className: 'form-group' }, el('label', { className: 'form-label', for: 'reg-model' }, 'Make & Model'), regModel, regModelErr),
      el('div', { className: 'quick-actions' },
        regSubmit,
        el('button', { className: 'btn btn-secondary', type: 'button', onClick: () => registerPanel.classList.add('hidden') }, 'Cancel')
      )
    );

    regForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearAlert(regAlert);
      const pVal = normalizePlate(regPlate.value);
      regPlate.value = pVal;
      const okP = setFieldError(regPlate, regPlateErr, /^[A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}$/.test(pVal) ? '' : 'Invalid format (e.g. TN49AB1234).');
      const okO = setFieldError(regOwner, regOwnerErr, regOwner.value.trim() ? '' : 'Owner name is required.');
      const okPh = setFieldError(regPhone, regPhoneErr, validatePhone(regPhone.value));
      const okM = setFieldError(regModel, regModelErr, regModel.value.trim() ? '' : 'Vehicle model is required.');
      if (!okP || !okO || !okPh || !okM) return;

      regSubmit.disabled = true;
      try {
        await api.post('/api/vehicles', {
          vehicleNumber: pVal,
          ownerName: regOwner.value.trim(),
          ownerPhone: normalizePhone(regPhone.value),
          vehicleType: regType.value,
          model: regModel.value.trim(),
        });
        showToast(`Vehicle ${pVal} registered.`);
        plateInput.value = pVal;
        registerPanel.classList.add('hidden');
        await lookupVehicle();
      } catch (err) {
        showAlert(regAlert, err.message || 'Unable to register vehicle.', 'error');
      } finally {
        regSubmit.disabled = false;
      }
    });

    registerPanel.appendChild(regForm);
    registerPanel.classList.remove('hidden');
  }

  root.append(issuedBanner, step1Card, step2Card);

  renderAppShell({
    user,
    pageTitle: 'Issue Fine',
    activePath: '/pages/officer-issue-fine.html',
    contentEl: root,
  });
})();
