/**
 * Reusable UI helpers: toast notifications, currency formatting, pagination, and state views.
 */
import { el } from '../core/dom.js';

let toastContainer = null;

function ensureToastContainer() {
  if (!toastContainer) {
    toastContainer = el('div', { className: 'toast-container', 'aria-live': 'polite' });
    document.body.appendChild(toastContainer);
  }
  return toastContainer;
}

export function showToast(message, type = 'success', durationMs = 3500) {
  const container = ensureToastContainer();
  const node = el('div', { className: `toast ${type}` }, message);
  container.appendChild(node);
  setTimeout(() => {
    node.remove();
  }, durationMs);
}

export function formatCurrency(value) {
  const num = Number(value);
  if (!Number.isFinite(num)) return '₹0.00';
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(num);
}

export function renderLoadingState(message = 'Loading…') {
  return el('div', { className: 'loading-state' },
    el('div', { className: 'spinner' }),
    el('p', {}, message)
  );
}

export function renderEmptyState(title, description) {
  return el('div', { className: 'empty-state' },
    el('h3', {}, title),
    el('p', {}, description)
  );
}

export function renderPagination({ page, pageSize, totalItems, totalPages, onPageChange }) {
  if (!totalItems || totalItems <= 0) return el('div', { className: 'hidden' });
  const start = (page - 1) * pageSize + 1;
  const end = Math.min(totalItems, page * pageSize);

  const prevBtn = el('button', {
    className: 'btn btn-secondary btn-sm',
    type: 'button',
    disabled: page <= 1 ? 'disabled' : false,
    onClick: () => onPageChange(page - 1),
  }, 'Previous');

  const nextBtn = el('button', {
    className: 'btn btn-secondary btn-sm',
    type: 'button',
    disabled: page >= totalPages ? 'disabled' : false,
    onClick: () => onPageChange(page + 1),
  }, 'Next');

  return el('div', { className: 'pagination' },
    el('span', {}, `Showing ${start}–${end} of ${totalItems}`),
    el('div', { className: 'pagination-controls' },
      prevBtn,
      el('span', {}, `Page ${page} of ${totalPages}`),
      nextBtn
    )
  );
}

export function debounce(fn, delayMs = 250) {
  let timer = null;
  return (...args) => {
    clearTimeout(timer);
    timer = setTimeout(() => fn(...args), delayMs);
  };
}

export function formatDate(iso) {
  if (!iso) return '—';
  // Handle YYYY-MM-DD without timezone shift
  if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) {
    const [y, m, d] = iso.split('-').map(Number);
    return new Date(y, m - 1, d).toLocaleDateString('en-IN');
  }
  const dt = new Date(iso);
  return Number.isNaN(dt.getTime()) ? iso : dt.toLocaleDateString('en-IN');
}

export function formatDateTime(iso) {
  if (!iso) return '—';
  const dt = new Date(iso);
  return Number.isNaN(dt.getTime()) ? iso : dt.toLocaleString('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  });
}

export function renderFineStatusBadge(fine) {
  const wrap = el('span', { className: 'status-stack' });
  if (fine.status === 'PAID') {
    wrap.appendChild(el('span', { className: 'badge badge-success' }, 'PAID'));
  } else if (fine.status === 'CANCELLED') {
    wrap.appendChild(el('span', { className: 'badge badge-neutral' }, 'CANCELLED'));
  } else {
    wrap.appendChild(el('span', { className: 'badge badge-warning' }, 'PENDING'));
    if (fine.isOverdue) {
      const days = fine.daysOverdue ? ` ${fine.daysOverdue}d` : '';
      wrap.appendChild(el('span', { className: 'badge badge-danger' }, `OVERDUE${days}`));
    }
  }
  return wrap;
}

/**
 * Renders an evidence <img> with graceful fallback if the photo file is missing (e.g. ephemeral cloud disk).
 */
export function createEvidenceImage(src, alt, style, compact = false) {
  const img = el('img', { src, alt, style });
  img.addEventListener('error', () => {
    const fallback = el('div', {
      className: 'badge badge-neutral',
      style: compact
        ? 'padding: 0.35rem 0.5rem; font-size: 0.72rem;'
        : 'width: 100%; padding: 1.5rem 1rem; justify-content: center; border-radius: var(--radius-sm);',
    }, compact ? 'No photo' : 'Evidence photo unavailable (file missing on server disk)');
    img.replaceWith(fallback);
  });
  return img;
}
