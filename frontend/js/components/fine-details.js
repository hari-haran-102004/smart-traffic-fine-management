/**
 * Shared modal to inspect full details of a traffic fine (challan).
 */
import { el } from '../core/dom.js';
import { openModal } from './modal.js';
import { createEvidenceImage, formatCurrency, formatDate, formatDateTime, renderFineStatusBadge } from './ui.js';

function detailItem(label, valueNode) {
  return el('div', { className: 'detail-item' },
    el('dt', {}, label),
    el('dd', {}, valueNode instanceof Node ? valueNode : (valueNode || '—'))
  );
}

export function openFineDetailsModal(fine) {
  const body = el('div', {},
    el('div', { style: 'margin-bottom: 1rem; display: flex; justify-content: space-between; align-items: center; gap: 0.75rem; flex-wrap: wrap;' },
      el('span', { className: 'mono', style: 'font-size: 1.05rem; font-weight: 800;' }, fine.challanNumber),
      renderFineStatusBadge(fine)
    ),
    el('dl', { className: 'detail-grid' },
      detailItem('Vehicle Number', el('span', { className: 'mono' }, fine.vehicleNumber)),
      detailItem('Vehicle Owner', `${fine.ownerName} (${fine.ownerPhone})`),
      detailItem('Violation', `${fine.violationName} (${fine.violationCode})`),
      detailItem('Amount (Locked)', formatCurrency(fine.amount)),
      detailItem('Location', fine.location),
      detailItem('Violation Time', formatDateTime(fine.violationTime)),
      detailItem('Issued At', formatDateTime(fine.createdAt)),
      detailItem('Due Date', formatDate(fine.dueDate)),
      detailItem('Issuing Officer', fine.officerBadge ? `${fine.officerName} (${fine.officerBadge})` : fine.officerName),
      fine.receiptNumber ? detailItem('Receipt Number', el('span', { className: 'mono' }, fine.receiptNumber)) : null,
      fine.cancelReason ? detailItem('Cancellation Reason', fine.cancelReason) : null
    ),
    fine.evidenceUrl
      ? el('div', { style: 'margin-top: 1.1rem;' },
          el('div', { className: 'form-label', style: 'margin-bottom: 0.4rem;' }, 'IoT Camera Evidence Photo'),
          el('div', { style: 'background: #0f172a; border-radius: var(--radius-sm); overflow: hidden; text-align: center;' },
            createEvidenceImage(
              fine.evidenceUrl,
              `Evidence photo for ${fine.challanNumber}`,
              'width: 100%; max-height: 260px; object-fit: contain; display: block;',
              false
            )
          )
        )
      : null
  );

  const footerButtons = [{ label: 'Close', className: 'btn-secondary' }];
  if (fine.paymentId) {
    footerButtons.push({
      label: 'View / Print Receipt',
      className: 'btn-primary',
      onClick: () => {
        window.location.href = `/pages/receipt.html?paymentId=${encodeURIComponent(fine.paymentId)}`;
      },
    });
  }

  openModal({
    title: 'Challan Details',
    bodyEl: body,
    footerButtons,
  });
}
