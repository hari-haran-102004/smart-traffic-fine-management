import { api } from '../core/api.js';
import { dashboardPathForRole, requireAuth } from '../core/auth.js';
import { el } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { formatCurrency, formatDate, formatDateTime } from '../components/ui.js';

function detailItem(label, valueNode) {
  return el('div', { className: 'detail-item' },
    el('dt', {}, label),
    el('dd', {}, valueNode instanceof Node ? valueNode : (valueNode || '—'))
  );
}

(async () => {
  const user = await requireAuth([]);
  if (!user) return;

  const params = new URLSearchParams(window.location.search);
  const paymentId = params.get('paymentId');
  const fineId = params.get('fineId');

  const wrapper = el('div', {});
  const actions = el('div', { className: 'receipt-actions no-print' },
    el('a', { className: 'btn btn-secondary', href: dashboardPathForRole(user.role) }, 'Back to Dashboard'),
    el('button', {
      className: 'btn btn-primary',
      type: 'button',
      id: 'print-btn',
      onClick: () => window.print(),
    }, 'Print Receipt')
  );

  let receipt = null;
  let errorMsg = '';
  try {
    if (paymentId && /^\d+$/.test(paymentId)) {
      const res = await api.get(`/api/payments/${paymentId}/receipt`);
      receipt = res.receipt;
    } else if (fineId && /^\d+$/.test(fineId)) {
      const res = await api.get(`/api/payments/by-fine/${fineId}`);
      receipt = res.receipt;
    } else {
      errorMsg = 'Missing receipt or fine identifier.';
    }
  } catch (err) {
    errorMsg = err.message || 'Unable to load payment receipt.';
  }

  if (errorMsg || !receipt) {
    wrapper.append(
      actions,
      el('div', { className: 'alert alert-error', style: 'max-width: 760px; margin: 0 auto;' }, errorMsg || 'Receipt not found.')
    );
  } else {
    const sheet = el('article', { className: 'receipt-sheet', id: 'receipt-sheet' },
      el('header', { className: 'receipt-header' },
        el('div', { className: 'receipt-brand' },
          el('span', { className: 'brand-mark' }, 'TF'),
          el('div', {},
            el('h2', {}, 'TrafficFine Payment Receipt'),
            el('p', {}, 'Vehicle Traffic Fine Management System')
          )
        ),
        el('div', { className: 'receipt-meta' },
          el('div', { className: 'badge badge-success', style: 'margin-bottom: 0.4rem;' }, 'PAID'),
          el('div', {}, el('strong', { className: 'mono' }, receipt.receiptNumber)),
          el('div', { className: 'form-hint' }, `Paid ${formatDateTime(receipt.paidAt)}`)
        )
      ),
      el('dl', { className: 'detail-grid' },
        detailItem('Receipt Number', el('span', { className: 'mono' }, receipt.receiptNumber)),
        detailItem('Challan Number', el('span', { className: 'mono' }, receipt.challanNumber)),
        detailItem('Payment Method', `${receipt.method} (Simulated)`),
        detailItem('Payment Date', formatDateTime(receipt.paidAt)),
        detailItem('Vehicle Number', el('span', { className: 'mono' }, receipt.vehicleNumber)),
        detailItem('Vehicle Type & Model', `${receipt.vehicleType} — ${receipt.vehicleModel}`),
        detailItem('Registered Owner', `${receipt.ownerName} (${receipt.ownerPhone})`),
        detailItem('Violation', `${receipt.violationName} (${receipt.violationCode})`),
        detailItem('Violation Location', receipt.location),
        detailItem('Violation Time', formatDateTime(receipt.violationTime)),
        detailItem('Original Due Date', formatDate(receipt.dueDate)),
        detailItem('Issuing Officer', receipt.officerBadge ? `${receipt.officerName} (${receipt.officerBadge})` : receipt.officerName)
      ),
      el('div', { className: 'receipt-total-box' },
        el('span', { className: 'receipt-total-label' }, 'Total Amount Paid'),
        el('span', { className: 'receipt-total-amount' }, formatCurrency(receipt.amount))
      ),
      el('footer', { className: 'receipt-footer-note' },
        'SIMULATED TRANSACTION — Generated electronically for demonstration purposes. Valid as a project payment receipt; no signature required.'
      )
    );
    wrapper.append(actions, sheet);
  }

  renderAppShell({
    user,
    pageTitle: 'Payment Receipt',
    activePath: '/pages/owner-payment.html',
    contentEl: wrapper,
  });
})();
