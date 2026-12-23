import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert, wirePasswordToggles } from '../core/dom.js';
import {
  normalizePhone,
  setFieldError,
  validateEmail,
  validateFullName,
  validatePasswordStrength,
  validatePhone,
} from '../core/validate.js';
import { renderAppShell } from '../components/sidebar.js';
import { confirmDialog, openModal } from '../components/modal.js';
import {
  debounce,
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

function formatDate(iso) {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString();
}

async function loadOfficers() {
  tableArea.innerHTML = '';
  paginationArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading traffic officers…'));

  const params = new URLSearchParams({
    page: String(state.page),
    pageSize: String(state.pageSize),
    active: state.activeFilter,
  });
  if (state.search.trim()) params.set('search', state.search.trim());

  try {
    const data = await api.get(`/api/users/officers?${params.toString()}`);
    tableArea.innerHTML = '';
    const items = data.items || [];
    if (items.length === 0) {
      tableArea.appendChild(
        renderEmptyState('No officers found', 'Try adjusting your search or filter, or add a new officer.')
      );
      return;
    }

    const tbody = el('tbody', {});
    for (const officer of items) {
      const statusBadge = officer.active
        ? el('span', { className: 'badge badge-success' }, 'Active')
        : el('span', { className: 'badge badge-neutral' }, 'Inactive');

      const toggleBtn = el('button', {
        className: `btn btn-sm ${officer.active ? 'btn-danger' : 'btn-secondary'}`,
        type: 'button',
        onClick: () => handleToggleStatus(officer),
      }, officer.active ? 'Deactivate' : 'Reactivate');

      const editBtn = el('button', {
        className: 'btn btn-secondary btn-sm',
        type: 'button',
        onClick: () => openOfficerModal(officer),
      }, 'Edit');

      tbody.appendChild(
        el('tr', {},
          el('td', {},
            el('strong', {}, officer.fullName),
            officer.mustChangePassword
              ? el('div', { className: 'form-hint' }, 'Password change pending')
              : null
          ),
          el('td', { className: 'mono' }, officer.badgeNumber || '—'),
          el('td', {}, officer.email),
          el('td', {}, officer.phone),
          el('td', {}, statusBadge),
          el('td', {}, formatDate(officer.createdAt)),
          el('td', {}, el('div', { className: 'table-actions' }, editBtn, toggleBtn))
        )
      );
    }

    tableArea.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Name'),
              el('th', {}, 'Badge #'),
              el('th', {}, 'Email'),
              el('th', {}, 'Phone'),
              el('th', {}, 'Status'),
              el('th', {}, 'Joined'),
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
          loadOfficers();
        },
      })
    );
  } catch (err) {
    tableArea.innerHTML = '';
    tableArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load officers.'));
  }
}

async function handleToggleStatus(officer) {
  const nextActive = !officer.active;
  const confirmed = await confirmDialog({
    title: nextActive ? 'Reactivate Officer?' : 'Deactivate Officer?',
    message: nextActive
      ? `Allow ${officer.fullName} (${officer.badgeNumber}) to sign in and issue fines again?`
      : `Deactivate ${officer.fullName} (${officer.badgeNumber})? They will be signed out immediately and unable to access the portal.`,
    confirmLabel: nextActive ? 'Reactivate' : 'Deactivate',
    confirmClass: nextActive ? 'btn-primary' : 'btn-danger',
  });
  if (!confirmed) return;

  try {
    const data = await api.patch(`/api/users/officers/${officer.id}/status`, { active: nextActive });
    showToast(data.message || 'Officer status updated.');
    loadOfficers();
  } catch (err) {
    showToast(err.message || 'Failed to update officer status.', 'error');
  }
}

function openOfficerModal(existing = null) {
  const isEdit = Boolean(existing);
  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });

  const nameInput = el('input', { className: 'form-input', type: 'text', id: 'off-name', value: existing?.fullName || '', placeholder: 'e.g. Suresh Babu' });
  const nameErr = el('div', { className: 'field-error' });

  const badgeInput = el('input', { className: 'form-input mono', type: 'text', id: 'off-badge', value: existing?.badgeNumber || '', placeholder: 'e.g. TN-TRF-1002' });
  const badgeErr = el('div', { className: 'field-error' });

  const emailInput = el('input', { className: 'form-input', type: 'email', id: 'off-email', value: existing?.email || '', placeholder: 'officer2@trafficfine.local' });
  const emailErr = el('div', { className: 'field-error' });

  const phoneInput = el('input', { className: 'form-input', type: 'tel', id: 'off-phone', value: existing?.phone || '', placeholder: '9876543211' });
  const phoneErr = el('div', { className: 'field-error' });

  const pwdInput = el('input', { className: 'form-input', type: 'password', id: 'off-pwd', placeholder: 'Min 8 chars, letters & numbers' });
  const pwdErr = el('div', { className: 'field-error' });

  const form = el('form', { novalidate: 'novalidate' },
    alertBox,
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'off-name' }, 'Full Name'),
      nameInput, nameErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'off-badge' }, 'Badge Number'),
      badgeInput, badgeErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'off-email' }, 'Email Address'),
      emailInput, emailErr
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'off-phone' }, 'Phone Number (10 digits)'),
      phoneInput, phoneErr
    ),
    !isEdit ? el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'off-pwd' }, 'Temporary Password'),
      el('div', { className: 'password-wrap' },
        pwdInput,
        el('button', { type: 'button', className: 'password-toggle', 'data-target': 'off-pwd' }, 'Show')
      ),
      el('div', { className: 'form-hint' }, 'The officer must change this password on first login.'),
      pwdErr
    ) : null
  );

  wirePasswordToggles(form);

  openModal({
    title: isEdit ? 'Edit Traffic Officer' : 'Add Traffic Officer',
    bodyEl: form,
    footerButtons: [
      { label: 'Cancel', className: 'btn-secondary' },
      {
        label: isEdit ? 'Save Changes' : 'Create Officer',
        className: 'btn-primary',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          const okName = setFieldError(nameInput, nameErr, validateFullName(nameInput.value));
          const okBadge = setFieldError(badgeInput, badgeErr, badgeInput.value.trim() ? '' : 'Badge number is required.');
          const okEmail = setFieldError(emailInput, emailErr, validateEmail(emailInput.value));
          const okPhone = setFieldError(phoneInput, phoneErr, validatePhone(phoneInput.value));
          const okPwd = isEdit ? true : setFieldError(pwdInput, pwdErr, validatePasswordStrength(pwdInput.value, 'Temporary password'));
          if (!okName || !okBadge || !okEmail || !okPhone || !okPwd) return;

          button.disabled = true;
          try {
            const payload = {
              fullName: nameInput.value.trim(),
              badgeNumber: badgeInput.value.trim().toUpperCase(),
              email: emailInput.value.trim(),
              phone: normalizePhone(phoneInput.value),
            };
            let res;
            if (isEdit) {
              res = await api.put(`/api/users/officers/${existing.id}`, payload);
            } else {
              payload.password = pwdInput.value;
              res = await api.post('/api/users/officers', payload);
            }
            showToast(res.message || 'Saved successfully.');
            close();
            loadOfficers();
          } catch (err) {
            showAlert(alertBox, err.message || 'Unable to save officer.', 'error');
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
    placeholder: 'Search name, badge, email or phone…',
    'aria-label': 'Search officers',
  });
  searchInput.addEventListener('input', debounce(() => {
    state.search = searchInput.value;
    state.page = 1;
    loadOfficers();
  }, 250));

  const statusSelect = el('select', { className: 'form-select', 'aria-label': 'Filter by status' },
    el('option', { value: 'all' }, 'All Statuses'),
    el('option', { value: 'true' }, 'Active Only'),
    el('option', { value: 'false' }, 'Inactive Only')
  );
  statusSelect.addEventListener('change', () => {
    state.activeFilter = statusSelect.value;
    state.page = 1;
    loadOfficers();
  });

  const addBtn = el('button', {
    className: 'btn btn-primary',
    type: 'button',
    onClick: () => openOfficerModal(null),
  }, '+ Add Officer');

  tableArea = el('div', {});
  paginationArea = el('div', {});

  const content = el('section', { className: 'card' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'Traffic Officers'),
        el('p', {}, 'Create, update, and deactivate officer accounts. Deactivated officers are signed out immediately.')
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
    pageTitle: 'Manage Officers',
    activePath: '/pages/admin-officers.html',
    contentEl: content,
  });

  loadOfficers();
})();
