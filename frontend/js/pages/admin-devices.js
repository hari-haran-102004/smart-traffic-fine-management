import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { setFieldError } from '../core/validate.js';
import { renderAppShell } from '../components/sidebar.js';
import { confirmDialog, openModal } from '../components/modal.js';
import {
  formatDateTime,
  renderEmptyState,
  renderLoadingState,
  showToast,
} from '../components/ui.js';

let tableArea = null;
let violationTypes = [];

function showOneTimeKeyModal(device, plainKey, title = 'Device API Key Generated') {
  const keyInput = el('input', {
    className: 'form-input mono',
    type: 'text',
    value: plainKey,
    readonly: 'readonly',
    id: 'one-time-api-key',
  });

  const copyBtn = el('button', {
    className: 'btn btn-secondary',
    type: 'button',
    onClick: async () => {
      try {
        await navigator.clipboard.writeText(plainKey);
        showToast('API key copied to clipboard.');
      } catch {
        keyInput.select();
        document.execCommand('copy');
        showToast('API key copied.');
      }
    },
  }, 'Copy Key');

  const body = el('div', {},
    el('div', { className: 'alert alert-warning' },
      'Copy this API key now. Only its SHA-256 hash is stored in the database — this key will NEVER be shown again.'
    ),
    el('p', { style: 'margin-bottom: 0.75rem;' },
      `Device: ${device.name} (${device.location})`
    ),
    el('div', { style: 'display: flex; gap: 0.5rem; align-items: center;' }, keyInput, copyBtn)
  );

  openModal({
    title,
    bodyEl: body,
    footerButtons: [{ label: 'I Have Copied It', className: 'btn-primary' }],
  });
}

async function loadDevices() {
  tableArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading registered IoT camera devices…'));

  try {
    const data = await api.get('/api/devices');
    const items = data.items || [];
    tableArea.innerHTML = '';
    if (items.length === 0) {
      tableArea.appendChild(
        renderEmptyState('No IoT devices registered', 'Register an ESP32-CAM or simulator device to generate an API key.')
      );
      return;
    }

    const tbody = el('tbody', {});
    for (const d of items) {
      const actions = el('div', { className: 'table-actions' },
        el('button', {
          className: 'btn btn-secondary btn-sm',
          type: 'button',
          onClick: () => openDeviceModal(d),
        }, 'Edit'),
        el('button', {
          className: 'btn btn-secondary btn-sm',
          type: 'button',
          onClick: () => handleRotateKey(d),
        }, 'Rotate Key'),
        el('button', {
          className: `btn btn-sm ${d.active ? 'btn-danger' : 'btn-primary'}`,
          type: 'button',
          onClick: () => handleToggleStatus(d),
        }, d.active ? 'Deactivate' : 'Activate')
      );

      tbody.appendChild(
        el('tr', {},
          el('td', {}, el('strong', {}, d.name)),
          el('td', {}, d.location),
          el('td', {},
            el('div', {}, d.defaultViolationName),
            el('div', { className: 'form-hint mono' }, d.defaultViolationCode)
          ),
          el('td', { className: 'mono' }, d.apiKeyPrefix),
          el('td', {},
            d.active
              ? el('span', { className: 'badge badge-success' }, 'Active')
              : el('span', { className: 'badge badge-neutral' }, 'Inactive')
          ),
          el('td', {}, d.lastSeenAt ? formatDateTime(d.lastSeenAt) : 'Never'),
          el('td', {}, actions)
        )
      );
    }

    tableArea.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Device Name'),
              el('th', {}, 'Location'),
              el('th', {}, 'Default Violation'),
              el('th', {}, 'API Key Prefix'),
              el('th', {}, 'Status'),
              el('th', {}, 'Last Seen'),
              el('th', {}, 'Actions')
            )
          ),
          tbody
        )
      )
    );
  } catch (err) {
    tableArea.innerHTML = '';
    tableArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load devices.'));
  }
}

async function handleToggleStatus(device) {
  const nextActive = !device.active;
  const ok = await confirmDialog({
    title: nextActive ? 'Activate Device?' : 'Deactivate Device?',
    message: nextActive
      ? `Allow "${device.name}" to upload captures again?`
      : `Deactivate "${device.name}"? Uploads using its API key will be rejected immediately.`,
    confirmLabel: nextActive ? 'Activate' : 'Deactivate',
    confirmClass: nextActive ? 'btn-primary' : 'btn-danger',
  });
  if (!ok) return;

  try {
    const res = await api.patch(`/api/devices/${device.id}/status`, { active: nextActive });
    showToast(res.message || 'Device status updated.');
    loadDevices();
  } catch (err) {
    showToast(err.message || 'Unable to update status.', 'error');
  }
}

async function handleRotateKey(device) {
  const ok = await confirmDialog({
    title: 'Rotate Device API Key?',
    message: `Generate a new API key for "${device.name}"? The existing key will stop working immediately.`,
    confirmLabel: 'Rotate Key',
    confirmClass: 'btn-danger',
  });
  if (!ok) return;

  try {
    const res = await api.post(`/api/devices/${device.id}/rotate-key`, {});
    await loadDevices();
    showOneTimeKeyModal(res.device, res.apiKey, 'API Key Rotated');
  } catch (err) {
    showToast(err.message || 'Unable to rotate key.', 'error');
  }
}

function openDeviceModal(existing = null) {
  const isEdit = Boolean(existing);
  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });

  const nameInput = el('input', { className: 'form-input', type: 'text', id: 'dev-name', value: existing?.name || '', placeholder: 'e.g. ESP32-CAM Gate 1' });
  const nameErr = el('div', { className: 'field-error' });

  const locInput = el('input', { className: 'form-input', type: 'text', id: 'dev-loc', value: existing?.location || '', placeholder: 'e.g. Anna Salai North Signal' });
  const locErr = el('div', { className: 'field-error' });

  const vtSelect = el('select', { className: 'form-select', id: 'dev-vt' },
    el('option', { value: '' }, 'Select default violation type…'),
    ...violationTypes.map((vt) =>
      el('option', {
        value: String(vt.id),
        selected: existing && existing.defaultViolationTypeId === vt.id ? 'selected' : false,
      }, `${vt.name} (${vt.code})`)
    )
  );
  const vtErr = el('div', { className: 'field-error' });

  const form = el('form', { novalidate: 'novalidate' },
    alertBox,
    el('div', { className: 'alert alert-info' },
      'The camera does not detect violations by itself — the violation type comes from this device configuration or trigger setting.'
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'dev-name' }, 'Device Name'),
      nameInput, nameErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'dev-loc' }, 'Installed Location'),
      locInput, locErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'dev-vt' }, 'Default Violation Type'),
      vtSelect, vtErr
    )
  );

  openModal({
    title: isEdit ? 'Edit IoT Device' : 'Register IoT Camera Device',
    bodyEl: form,
    footerButtons: [
      { label: 'Cancel', className: 'btn-secondary' },
      {
        label: isEdit ? 'Save Changes' : 'Register & Generate Key',
        className: 'btn-primary',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          const okN = setFieldError(nameInput, nameErr, nameInput.value.trim() ? '' : 'Device name is required.');
          const okL = setFieldError(locInput, locErr, locInput.value.trim() ? '' : 'Location is required.');
          const okV = setFieldError(vtSelect, vtErr, vtSelect.value ? '' : 'Select a violation type.');
          if (!okN || !okL || !okV) return;

          button.disabled = true;
          try {
            const payload = {
              name: nameInput.value.trim(),
              location: locInput.value.trim(),
              defaultViolationTypeId: Number(vtSelect.value),
            };
            if (isEdit) {
              const res = await api.put(`/api/devices/${existing.id}`, payload);
              showToast(res.message || 'Device updated.');
              close();
              loadDevices();
            } else {
              const res = await api.post('/api/devices', payload);
              close();
              await loadDevices();
              showOneTimeKeyModal(res.device, res.apiKey);
            }
          } catch (err) {
            showAlert(alertBox, err.message || 'Unable to save device.', 'error');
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

  try {
    const vtRes = await api.get('/api/violation-types?pageSize=100');
    violationTypes = vtRes.items || [];
  } catch {
    violationTypes = [];
  }

  tableArea = el('div', {});
  const content = el('section', { className: 'card' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'Registered IoT Camera Devices'),
        el('p', {}, 'Manage ESP32-CAM units and simulator triggers. API keys are shown once and stored strictly as SHA-256 hashes.')
      ),
      el('button', {
        className: 'btn btn-primary',
        type: 'button',
        onClick: () => openDeviceModal(null),
      }, '+ Register Device')
    ),
    tableArea
  );

  renderAppShell({
    user,
    pageTitle: 'IoT Devices',
    activePath: '/pages/admin-devices.html',
    contentEl: content,
  });

  loadDevices();
})();
