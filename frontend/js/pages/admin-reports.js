import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { formatCurrency, renderEmptyState, renderLoadingState, showToast } from '../components/ui.js';

const state = {
  from: '',
  to: '',
  minFines: 2,
  activeTab: 'by-violation',
};

let alertBox = null;
let summaryGrid = null;
let tabContent = null;

function buildRangeQuery(extra = {}) {
  const params = new URLSearchParams();
  if (state.from) params.set('from', state.from);
  if (state.to) params.set('to', state.to);
  for (const [k, v] of Object.entries(extra)) {
    if (v !== null && v !== undefined && v !== '') params.set(k, String(v));
  }
  const qs = params.toString();
  return qs ? `?${qs}` : '';
}

function statCard(label, value, sub = '') {
  return el('div', { className: 'stat-card' },
    el('div', { className: 'stat-label' }, label),
    el('div', { className: 'stat-value' }, String(value)),
    sub ? el('div', { className: 'stat-sub' }, sub) : null
  );
}

async function downloadCsv(type, btn) {
  clearAlert(alertBox);
  if (btn) btn.disabled = true;
  try {
    const query = buildRangeQuery({ type, minFines: type === 'repeat-offenders' ? state.minFines : undefined });
    const res = await fetch(`/api/reports/export${query}`, {
      method: 'GET',
      credentials: 'same-origin',
    });
    if (!res.ok) {
      let msg = `Export failed (${res.status}).`;
      try {
        const err = await res.json();
        if (err && err.error) msg = err.error;
      } catch {
        // ignore JSON parse failure
      }
      throw new Error(msg);
    }
    const blob = await res.blob();
    const disposition = res.headers.get('content-disposition') || '';
    const match = disposition.match(/filename="([^"]+)"/);
    const filename = match ? match[1] : `trafficfine-${type}.csv`;

    const url = URL.createObjectURL(blob);
    const link = el('a', { href: url, download: filename, className: 'hidden' });
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    showToast(`Downloaded ${filename}`);
  } catch (err) {
    showAlert(alertBox, err.message || 'Unable to export CSV.', 'error');
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function loadSummary() {
  summaryGrid.innerHTML = '';
  summaryGrid.appendChild(renderLoadingState('Calculating totals…'));
  try {
    const s = await api.get(`/api/reports/summary${buildRangeQuery()}`);
    summaryGrid.innerHTML = '';
    summaryGrid.append(
      statCard('Total Collected', formatCurrency(s.totalCollected), `${s.paidCount} paid challans`),
      statCard('Total Pending', formatCurrency(s.totalPending), `${s.pendingCount} unpaid challans`),
      statCard('Total Overdue', formatCurrency(s.totalOverdue), `${s.overdueCount} past due date`),
      statCard('Total Fines', s.totalFines, `${s.cancelledCount} cancelled (${formatCurrency(s.totalCancelled)})`)
    );
  } catch (err) {
    summaryGrid.innerHTML = '';
    showAlert(alertBox, err.message || 'Unable to load summary metrics.', 'error');
  }
}

async function loadByViolation() {
  tabContent.innerHTML = '';
  tabContent.appendChild(renderLoadingState('Loading violation breakdown…'));
  try {
    const res = await api.get(`/api/reports/by-violation${buildRangeQuery()}`);
    const items = res.items || [];
    tabContent.innerHTML = '';
    if (items.length === 0) {
      tabContent.appendChild(renderEmptyState('No data', 'No violation types found for this period.'));
      return;
    }

    const maxFines = Math.max(1, ...items.map((r) => Number(r.totalFines || 0)));
    const tbody = el('tbody', {});
    for (const r of items) {
      const pct = Math.round((Number(r.totalFines || 0) / maxFines) * 100);
      const fill = el('div', { className: 'bar-fill' });
      fill.style.width = `${pct}%`;

      tbody.appendChild(
        el('tr', {},
          el('td', {},
            el('strong', {}, r.name),
            el('div', { className: 'form-hint mono' }, r.code)
          ),
          el('td', { className: 'text-right' }, formatCurrency(r.currentRate)),
          el('td', { className: 'text-right' }, el('strong', {}, String(r.totalFines))),
          el('td', {}, el('div', { className: 'bar-track', title: `${r.totalFines} fines` }, fill)),
          el('td', { className: 'text-right' }, formatCurrency(r.collectedAmount)),
          el('td', { className: 'text-right' }, formatCurrency(r.pendingAmount)),
          el('td', { className: 'text-right' }, String(r.cancelledCount))
        )
      );
    }

    tabContent.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Violation Type'),
              el('th', { className: 'text-right' }, 'Current Rate'),
              el('th', { className: 'text-right' }, 'Count'),
              el('th', {}, 'Distribution'),
              el('th', { className: 'text-right' }, 'Collected'),
              el('th', { className: 'text-right' }, 'Pending'),
              el('th', { className: 'text-right' }, 'Cancelled')
            )
          ),
          tbody
        )
      )
    );
  } catch (err) {
    tabContent.innerHTML = '';
    showAlert(alertBox, err.message || 'Unable to load violation report.', 'error');
  }
}

async function loadOfficerActivity() {
  tabContent.innerHTML = '';
  tabContent.appendChild(renderLoadingState('Loading officer activity…'));
  try {
    const res = await api.get(`/api/reports/officer-activity${buildRangeQuery()}`);
    const items = res.items || [];
    tabContent.innerHTML = '';
    if (items.length === 0) {
      tabContent.appendChild(renderEmptyState('No officers', 'No traffic officers are registered yet.'));
      return;
    }

    const tbody = el('tbody', {});
    for (const r of items) {
      tbody.appendChild(
        el('tr', {},
          el('td', {},
            el('strong', {}, r.fullName),
            el('div', { className: 'form-hint mono' }, r.badgeNumber || '—')
          ),
          el('td', {},
            r.active
              ? el('span', { className: 'badge badge-success' }, 'Active')
              : el('span', { className: 'badge badge-neutral' }, 'Inactive')
          ),
          el('td', { className: 'text-right' }, el('strong', {}, String(r.totalIssued))),
          el('td', { className: 'text-right' }, String(r.paidCount)),
          el('td', { className: 'text-right' }, String(r.pendingCount)),
          el('td', { className: 'text-right' }, String(r.cancelledCount)),
          el('td', { className: 'text-right' }, formatCurrency(r.collectedAmount)),
          el('td', { className: 'text-right' }, formatCurrency(r.pendingAmount))
        )
      );
    }

    tabContent.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Officer'),
              el('th', {}, 'Status'),
              el('th', { className: 'text-right' }, 'Issued'),
              el('th', { className: 'text-right' }, 'Paid'),
              el('th', { className: 'text-right' }, 'Pending'),
              el('th', { className: 'text-right' }, 'Cancelled'),
              el('th', { className: 'text-right' }, 'Collected'),
              el('th', { className: 'text-right' }, 'Pending Amt')
            )
          ),
          tbody
        )
      )
    );
  } catch (err) {
    tabContent.innerHTML = '';
    showAlert(alertBox, err.message || 'Unable to load officer activity report.', 'error');
  }
}

async function loadRepeatOffenders() {
  tabContent.innerHTML = '';
  tabContent.appendChild(renderLoadingState('Finding repeat offenders…'));
  try {
    const res = await api.get(`/api/reports/repeat-offenders${buildRangeQuery({ minFines: state.minFines })}`);
    const items = res.items || [];
    tabContent.innerHTML = '';
    if (items.length === 0) {
      tabContent.appendChild(
        renderEmptyState('No repeat offenders', `No vehicles have ${state.minFines} or more non-cancelled fines in this date range.`)
      );
      return;
    }

    const tbody = el('tbody', {});
    for (const r of items) {
      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, el('strong', {}, r.vehicleNumber)),
          el('td', {},
            el('div', {}, r.ownerName),
            el('div', { className: 'form-hint' }, r.ownerPhone)
          ),
          el('td', {}, r.vehicleType),
          el('td', { className: 'text-right' }, el('span', { className: 'badge badge-danger' }, `${r.totalFines} fines`)),
          el('td', { className: 'text-right' }, String(r.unpaidCount)),
          el('td', { className: 'text-right' }, formatCurrency(r.totalAmount)),
          el('td', { className: 'text-right' }, el('strong', {}, formatCurrency(r.unpaidAmount)))
        )
      );
    }

    tabContent.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Vehicle #'),
              el('th', {}, 'Owner'),
              el('th', {}, 'Type'),
              el('th', { className: 'text-right' }, 'Fines'),
              el('th', { className: 'text-right' }, 'Unpaid'),
              el('th', { className: 'text-right' }, 'Total Amount'),
              el('th', { className: 'text-right' }, 'Unpaid Amount')
            )
          ),
          tbody
        )
      )
    );
  } catch (err) {
    tabContent.innerHTML = '';
    showAlert(alertBox, err.message || 'Unable to load repeat offenders report.', 'error');
  }
}

async function refreshActiveTab() {
  if (state.activeTab === 'by-violation') {
    await loadByViolation();
  } else if (state.activeTab === 'officer-activity') {
    await loadOfficerActivity();
  } else {
    await loadRepeatOffenders();
  }
}

async function refreshAll() {
  clearAlert(alertBox);
  if (state.from && state.to && state.from > state.to) {
    showAlert(alertBox, "'From' date cannot be after 'To' date.", 'error');
    return;
  }
  await Promise.all([loadSummary(), refreshActiveTab()]);
}

(async () => {
  const user = await requireAuth(['ADMIN']);
  if (!user) return;

  alertBox = el('div', { className: 'alert hidden', role: 'alert' });
  summaryGrid = el('section', { className: 'stats-grid' });
  tabContent = el('div', {});

  const fromInput = el('input', { className: 'form-input', type: 'date', id: 'rep-from', 'aria-label': 'From date', style: 'width: auto;' });
  const toInput = el('input', { className: 'form-input', type: 'date', id: 'rep-to', 'aria-label': 'To date', style: 'width: auto;' });
  const minFinesSelect = el('select', { className: 'form-select', id: 'rep-min-fines', 'aria-label': 'Minimum fines for repeat offenders', style: 'width: auto; min-width: 110px;' },
    el('option', { value: '2' }, '2+ fines'),
    el('option', { value: '3' }, '3+ fines'),
    el('option', { value: '4' }, '4+ fines'),
    el('option', { value: '5' }, '5+ fines')
  );

  const applyBtn = el('button', {
    className: 'btn btn-primary',
    type: 'button',
    onClick: () => {
      state.from = fromInput.value;
      state.to = toInput.value;
      state.minFines = Number(minFinesSelect.value) || 2;
      refreshAll();
    },
  }, 'Apply Filter');

  const resetBtn = el('button', {
    className: 'btn btn-secondary',
    type: 'button',
    onClick: () => {
      fromInput.value = '';
      toInput.value = '';
      minFinesSelect.value = '2';
      state.from = '';
      state.to = '';
      state.minFines = 2;
      refreshAll();
    },
  }, 'Reset');

  const exportFinesBtn = el('button', {
    className: 'btn btn-secondary btn-sm',
    type: 'button',
    onClick: (e) => downloadCsv('fines', e.currentTarget),
  }, 'Export All Fines CSV');

  const exportCurrentBtn = el('button', {
    className: 'btn btn-primary btn-sm',
    type: 'button',
    onClick: (e) => downloadCsv(state.activeTab, e.currentTarget),
  }, 'Export Current Tab CSV');

  const exportSummaryBtn = el('button', {
    className: 'btn btn-secondary btn-sm',
    type: 'button',
    onClick: (e) => downloadCsv('summary', e.currentTarget),
  }, 'Export Summary CSV');

  const filterCard = el('section', { className: 'card report-section' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'Analytics & Revenue Reports'),
        el('p', {}, 'Filter by violation date range and export any report as a spreadsheet-safe CSV file.')
      ),
      el('div', { className: 'quick-actions', style: 'margin-top: 0;' },
        exportSummaryBtn,
        exportFinesBtn
      )
    ),
    alertBox,
    el('div', { className: 'toolbar', style: 'margin-bottom: 0;' },
      el('div', { className: 'toolbar-filters' },
        el('label', { className: 'form-label', for: 'rep-from' }, 'From'),
        fromInput,
        el('label', { className: 'form-label', for: 'rep-to' }, 'To'),
        toInput,
        el('label', { className: 'form-label', for: 'rep-min-fines' }, 'Repeat threshold'),
        minFinesSelect,
        applyBtn,
        resetBtn
      )
    )
  );

  const tabDefs = [
    { key: 'by-violation', label: 'Fines by Violation' },
    { key: 'officer-activity', label: 'Officer Activity' },
    { key: 'repeat-offenders', label: 'Repeat Offenders' },
  ];
  const tabButtons = [];
  const tabsBar = el('div', { className: 'tabs', role: 'tablist' });
  for (const t of tabDefs) {
    const btn = el('button', {
      type: 'button',
      role: 'tab',
      className: `tab-btn${t.key === state.activeTab ? ' active' : ''}`,
      onClick: () => {
        state.activeTab = t.key;
        for (const item of tabButtons) {
          item.btn.classList.toggle('active', item.key === state.activeTab);
        }
        refreshActiveTab();
      },
    }, t.label);
    tabButtons.push({ key: t.key, btn });
    tabsBar.appendChild(btn);
  }

  const tabsCard = el('section', { className: 'card' },
    el('div', { className: 'card-header' },
      el('h2', { className: 'card-title' }, 'Detailed Breakdown'),
      exportCurrentBtn
    ),
    tabsBar,
    tabContent
  );

  renderAppShell({
    user,
    pageTitle: 'Reports & CSV Export',
    activePath: '/pages/admin-reports.html',
    contentEl: el('div', {}, filterCard, summaryGrid, tabsCard),
  });

  await refreshAll();
})();
