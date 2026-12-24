import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { setFieldError } from '../core/validate.js';
import { renderAppShell } from '../components/sidebar.js';
import { confirmDialog, openModal } from '../components/modal.js';
import {
  createEvidenceImage,
  debounce,
  formatCurrency,
  formatDateTime,
  renderEmptyState,
  renderLoadingState,
  renderPagination,
  showToast,
} from '../components/ui.js';

const state = {
  status: 'PENDING',
  search: '',
  page: 1,
  pageSize: 10,
};

let violationTypes = [];
let tableArea = null;
let paginationArea = null;

function ocrBadge(status) {
  switch (status) {
    case 'SUCCESS': return el('span', { className: 'badge badge-success' }, 'OCR OK');
    case 'UNAVAILABLE': return el('span', { className: 'badge badge-neutral' }, 'OCR N/A');
    case 'FAILED': return el('span', { className: 'badge badge-warning' }, 'Manual Entry');
    default: return el('span', { className: 'badge badge-info' }, status || 'PENDING');
  }
}

function captureStatusBadge(status) {
  switch (status) {
    case 'APPROVED': return el('span', { className: 'badge badge-success' }, 'APPROVED');
    case 'REJECTED': return el('span', { className: 'badge badge-danger' }, 'REJECTED');
    default: return el('span', { className: 'badge badge-warning' }, 'PENDING');
  }
}

function openReviewModal(capture) {
  const isPending = capture.status === 'PENDING';
  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });
  const ocrStatusWrap = el('span', {}, ocrBadge(capture.ocrStatus));
  const ocrTextPre = el('div', {
    className: 'mono',
    style: 'padding: 0.55rem 0.7rem; background: var(--surface-subtle); border: 1px solid var(--border); border-radius: var(--radius-sm); font-size: 0.8rem; max-height: 90px; overflow-y: auto; white-space: pre-wrap;',
  }, capture.ocrRawText || '(No OCR text recorded)');

  const plateInput = el('input', {
    className: 'form-input mono',
    type: 'text',
    id: 'rev-plate',
    value: capture.reviewedPlate || capture.ocrPlate || '',
    placeholder: 'e.g. TN49AB1234',
    readonly: isPending ? false : 'readonly',
  });
  const plateErr = el('div', { className: 'field-error' });

  const vtSelect = el('select', {
    className: 'form-select',
    id: 'rev-vt',
    disabled: isPending ? false : 'disabled',
  },
    el('option', { value: '' }, 'Select violation type…'),
    ...violationTypes.map((vt) =>
      el('option', {
        value: String(vt.id),
        selected: capture.violationTypeId === vt.id ? 'selected' : false,
      }, `${vt.name} (${vt.code}) — ${formatCurrency(vt.fineAmount)}`)
    )
  );
  const vtErr = el('div', { className: 'field-error' });

  const locInput = el('input', {
    className: 'form-input',
    type: 'text',
    id: 'rev-loc',
    value: capture.deviceLocation || '',
    readonly: isPending ? false : 'readonly',
  });

  const noteInput = el('textarea', {
    className: 'form-textarea',
    id: 'rev-note',
    rows: '2',
    placeholder: 'Optional review note (required when rejecting)',
    readonly: isPending ? false : 'readonly',
  }, capture.reviewNote || '');
  const noteErr = el('div', { className: 'field-error' });

  const rerunBtn = el('button', {
    className: 'btn btn-secondary btn-sm',
    type: 'button',
    onClick: async () => {
      rerunBtn.disabled = true;
      rerunBtn.textContent = 'Running OCR…';
      clearAlert(alertBox);
      try {
        const res = await api.post(`/api/iot/captures/${capture.id}/ocr`, {});
        const updated = res.capture;
        ocrStatusWrap.innerHTML = '';
        ocrStatusWrap.appendChild(ocrBadge(updated.ocrStatus));
        ocrTextPre.textContent = updated.ocrRawText || '(No text detected)';
        if (updated.ocrPlate && isPending && !plateInput.value.trim()) {
          plateInput.value = updated.ocrPlate;
        }
        showToast(res.message || 'OCR complete.');
      } catch (err) {
        showAlert(alertBox, err.message || 'OCR failed.', 'error');
      } finally {
        rerunBtn.disabled = false;
        rerunBtn.textContent = 'Re-run OCR';
      }
    },
  }, 'Re-run OCR');

  const body = el('div', {},
    alertBox,
    el('div', { style: 'margin-bottom: 1rem; text-align: center; background: #0f172a; border-radius: var(--radius-sm); overflow: hidden;' },
      createEvidenceImage(
        capture.imageUrl,
        `Evidence for capture ${capture.id}`,
        'width: 100%; max-height: 280px; object-fit: contain; display: block;',
        false
      )
    ),
    el('div', { style: 'display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 0.5rem; margin-bottom: 0.75rem;' },
      el('div', { style: 'display: flex; gap: 0.5rem; align-items: center; flex-wrap: wrap;' },
        captureStatusBadge(capture.status),
        ocrStatusWrap,
        el('span', { className: 'form-hint' }, `${capture.deviceName} · ${formatDateTime(capture.capturedAt)}`)
      ),
      isPending ? rerunBtn : null
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label' }, 'Raw OCR Output (verify against photo)'),
      ocrTextPre
    ),
    capture.challanNumber
      ? el('div', { className: 'alert alert-success' }, `Approved — Fine issued: ${capture.challanNumber}`)
      : null,
    el('div', { className: 'form-grid-2' },
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'rev-plate' }, 'Confirmed License Plate'),
        plateInput, plateErr
      ),
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'rev-vt' }, 'Violation Type (sets fine amount)'),
        vtSelect, vtErr
      )
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', for: 'rev-loc' }, 'Location'),
      locInput
    ),
    el('div', { className: 'form-group', style: 'margin-bottom: 0;' },
      el('label', { className: 'form-label', for: 'rev-note' }, 'Review Note / Rejection Reason'),
      noteInput, noteErr
    )
  );

  const footerButtons = [{ label: 'Close', className: 'btn-secondary' }];
  if (isPending) {
    footerButtons.push(
      {
        label: 'Reject Capture',
        className: 'btn-danger',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          if (!setFieldError(noteInput, noteErr, noteInput.value.trim() ? '' : 'Enter a rejection reason.')) return;
          const ok = await confirmDialog({
            title: 'Reject Capture?',
            message: 'No traffic fine will be created for this capture.',
            confirmLabel: 'Reject',
            confirmClass: 'btn-danger',
          });
          if (!ok) return;
          button.disabled = true;
          try {
            const res = await api.post(`/api/iot/captures/${capture.id}/reject`, {
              reviewNote: noteInput.value.trim(),
            });
            showToast(res.message || 'Capture rejected.');
            close();
            loadCaptures();
          } catch (err) {
            showAlert(alertBox, err.message || 'Unable to reject capture.', 'error');
            button.disabled = false;
          }
        },
      },
      {
        label: 'Approve & Issue Fine',
        className: 'btn-primary',
        onClick: async ({ close, button }) => {
          clearAlert(alertBox);
          const plate = plateInput.value.replace(/[\s-]+/g, '').toUpperCase();
          plateInput.value = plate;
          const okP = setFieldError(plateInput, plateErr, /^[A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}$/.test(plate) ? '' : 'Enter a valid plate (e.g. TN49AB1234).');
          const okV = setFieldError(vtSelect, vtErr, vtSelect.value ? '' : 'Select a violation type.');
          if (!okP || !okV) return;

          const vt = violationTypes.find((v) => String(v.id) === vtSelect.value);
          const ok = await confirmDialog({
            title: 'Approve & Create Fine?',
            message: `Issue a fine for ${plate} (${vt ? vt.name + ' — ' + formatCurrency(vt.fineAmount) : 'selected violation'})? A 30-day due date will be assigned and linked owners will be notified.`,
            confirmLabel: 'Approve & Issue',
            confirmClass: 'btn-primary',
          });
          if (!ok) return;

          button.disabled = true;
          try {
            const res = await api.post(`/api/iot/captures/${capture.id}/approve`, {
              plateNumber: plate,
              violationTypeId: Number(vtSelect.value),
              location: locInput.value.trim(),
              reviewNote: noteInput.value.trim(),
            });
            showToast(res.message || 'Capture approved and fine created.');
            close();
            loadCaptures();
          } catch (err) {
            showAlert(alertBox, err.message || 'Unable to approve capture.', 'error');
            button.disabled = false;
          }
        },
      }
    );
  }

  openModal({
    title: `Review Capture #${capture.id}`,
    bodyEl: body,
    footerButtons,
  });
}

async function loadCaptures() {
  tableArea.innerHTML = '';
  paginationArea.innerHTML = '';
  tableArea.appendChild(renderLoadingState('Loading captures…'));

  const params = new URLSearchParams({
    status: state.status,
    page: String(state.page),
    pageSize: String(state.pageSize),
  });
  if (state.search.trim()) params.set('search', state.search.trim());

  try {
    const data = await api.get(`/api/iot/captures?${params.toString()}`);
    const items = data.items || [];
    tableArea.innerHTML = '';
    if (items.length === 0) {
      tableArea.appendChild(
        renderEmptyState('No captures found', 'No camera captures match your current status filter.')
      );
      return;
    }

    const tbody = el('tbody', {});
    for (const c of items) {
      const thumb = createEvidenceImage(
        c.imageUrl,
        `Capture ${c.id}`,
        'width: 72px; height: 50px; object-fit: cover; border-radius: 6px; border: 1px solid var(--border); cursor: pointer;',
        true
      );
      thumb.addEventListener('click', () => openReviewModal(c));
      tbody.appendChild(
        el('tr', {},
          el('td', {}, thumb),
          el('td', {},
            el('strong', {}, c.deviceName),
            el('div', { className: 'form-hint' }, c.deviceLocation)
          ),
          el('td', {},
            el('div', {}, c.violationName || c.violationCode),
            el('div', { className: 'form-hint mono' }, c.violationCode)
          ),
          el('td', {},
            el('div', { className: 'mono', style: 'font-weight: 700;' }, c.reviewedPlate || c.ocrPlate || '—'),
            ocrBadge(c.ocrStatus)
          ),
          el('td', {}, formatDateTime(c.capturedAt)),
          el('td', {}, captureStatusBadge(c.status)),
          el('td', {},
            el('button', {
              className: `btn btn-sm ${c.status === 'PENDING' ? 'btn-primary' : 'btn-secondary'}`,
              type: 'button',
              onClick: () => openReviewModal(c),
            }, c.status === 'PENDING' ? 'Review' : 'View')
          )
        )
      );
    }

    tableArea.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Photo'),
              el('th', {}, 'Device'),
              el('th', {}, 'Violation'),
              el('th', {}, 'OCR / Plate'),
              el('th', {}, 'Captured At'),
              el('th', {}, 'Status'),
              el('th', {}, 'Action')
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
          loadCaptures();
        },
      })
    );
  } catch (err) {
    tableArea.innerHTML = '';
    tableArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load captures.'));
  }
}

(async () => {
  const user = await requireAuth(['ADMIN', 'OFFICER']);
  if (!user) return;

  try {
    const vtRes = await api.get('/api/violation-types?pageSize=100');
    violationTypes = vtRes.items || [];
  } catch {
    violationTypes = [];
  }

  const searchInput = el('input', {
    className: 'form-input',
    type: 'search',
    placeholder: 'Search device, location, plate…',
    'aria-label': 'Search captures',
  });
  searchInput.addEventListener('input', debounce(() => {
    state.search = searchInput.value;
    state.page = 1;
    loadCaptures();
  }, 250));

  const statusSelect = el('select', { className: 'form-select', 'aria-label': 'Filter by review status' },
    el('option', { value: 'PENDING', selected: 'selected' }, 'Pending Review'),
    el('option', { value: 'APPROVED' }, 'Approved'),
    el('option', { value: 'REJECTED' }, 'Rejected'),
    el('option', { value: 'ALL' }, 'All Captures')
  );
  statusSelect.addEventListener('change', () => {
    state.status = statusSelect.value;
    state.page = 1;
    loadCaptures();
  });

  tableArea = el('div', {});
  paginationArea = el('div', {});

  const content = el('section', { className: 'card' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'IoT Capture Review Queue'),
        el('p', {}, 'Inspect uploaded photos, correct OCR license plates, and approve or reject. Fines are created ONLY after approval.')
      ),
      el('a', { className: 'btn btn-secondary', href: '/pages/camera-simulator.html' }, 'Open Camera Simulator')
    ),
    el('div', { className: 'toolbar' },
      el('div', { className: 'toolbar-filters' }, searchInput, statusSelect)
    ),
    tableArea,
    paginationArea
  );

  renderAppShell({
    user,
    pageTitle: 'Capture Review',
    activePath: '/pages/capture-review.html',
    contentEl: content,
  });

  loadCaptures();
})();
