/**
 * Accessible modal dialog and confirmation prompt helper (replaces alert/confirm).
 */
import { el } from '../core/dom.js';

export function openModal({ title, bodyEl, footerButtons = [], onClose }) {
  const backdrop = el('div', { className: 'modal-backdrop', role: 'dialog', 'aria-modal': 'true' });

  const close = () => {
    document.removeEventListener('keydown', onKeyDown);
    backdrop.remove();
    if (typeof onClose === 'function') onClose();
  };

  const onKeyDown = (e) => {
    if (e.key === 'Escape') close();
  };

  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) close();
  });
  document.addEventListener('keydown', onKeyDown);

  const header = el('div', { className: 'modal-header' },
    el('h2', {}, title),
    el('button', {
      className: 'modal-close',
      type: 'button',
      'aria-label': 'Close dialog',
      onClick: close,
    }, '×')
  );

  const body = el('div', { className: 'modal-body' }, bodyEl);
  const footer = el('div', { className: 'modal-footer' },
    footerButtons.map((btn) =>
      el('button', {
        className: `btn ${btn.className || 'btn-secondary'}`,
        type: 'button',
        id: btn.id || false,
        onClick: async (e) => {
          if (btn.onClick) await btn.onClick({ close, button: e.currentTarget });
          else close();
        },
      }, btn.label)
    )
  );

  const modal = el('div', { className: 'modal' }, header, body, footer);
  backdrop.appendChild(modal);
  document.body.appendChild(backdrop);

  return { close, modal, backdrop };
}

export function confirmDialog({ title, message, confirmLabel = 'Confirm', confirmClass = 'btn-danger', cancelLabel = 'Cancel' }) {
  return new Promise((resolve) => {
    let settled = false;
    const finish = (val) => {
      if (!settled) {
        settled = true;
        resolve(val);
      }
    };
    openModal({
      title,
      bodyEl: el('p', {}, message),
      onClose: () => finish(false),
      footerButtons: [
        { label: cancelLabel, className: 'btn-secondary', onClick: ({ close }) => { finish(false); close(); } },
        { label: confirmLabel, className: confirmClass, onClick: ({ close }) => { finish(true); close(); } },
      ],
    });
  });
}
