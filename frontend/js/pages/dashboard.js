import { api } from '../core/api.js';
import { requireAuth, roleLabel } from '../core/auth.js';
import { el } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { openFineDetailsModal } from '../components/fine-details.js';
import {
  formatCurrency,
  formatDate,
  renderEmptyState,
  renderFineStatusBadge,
} from '../components/ui.js';

const requiredRole = document.body.getAttribute('data-required-role') || '';

function buildStatCard(label, value, sub, accentClass) {
  return el('div', { className: 'col-span-3' },
    el('div', { className: `stat-card ${accentClass}` },
      el('div', { className: 'stat-label' }, label),
      el('div', { className: 'stat-value' }, String(value)),
      sub ? el('div', { className: 'stat-sub' }, sub) : null
    )
  );
}

function buildChartRow(label, valueText, pct, colorClass = '') {
  const fill = el('div', { className: `chart-bar-fill ${colorClass}` });
  fill.style.width = `${Math.max(0, Math.min(100, Math.round(pct)))}%`;
  return el('div', { className: 'chart-row' },
    el('span', { className: 'chart-label', title: label }, label),
    el('div', { className: 'chart-bar-track' }, fill),
    el('span', { className: 'chart-val' }, valueText)
  );
}

function titleForRole(role) {
  switch (role) {
    case 'ADMIN': return 'Administrator Dashboard';
    case 'OFFICER': return 'Traffic Officer Dashboard';
    case 'OWNER': return 'Vehicle Owner Dashboard';
    default: return 'Dashboard';
  }
}

(async () => {
  const user = await requireAuth(requiredRole ? [requiredRole] : []);
  if (!user) return;

  const grid = el('div', { className: 'grid-12' });

  // Row 1: KPI summary cards
  let s = null;
  try {
    s = await api.get('/api/fines/summary');
    grid.append(
      buildStatCard(
        user.role === 'OFFICER' ? 'Issued by You' : 'Total Fines',
        s.totalFines,
        `${s.cancelledCount} cancelled`,
        'accent-blue'
      ),
      buildStatCard(
        user.role === 'OWNER' ? 'Total Paid' : 'Total Collected',
        formatCurrency(s.paidAmount),
        `${s.paidCount} paid challans`,
        'accent-green'
      ),
      buildStatCard(
        'Pending Amount',
        formatCurrency(s.pendingAmount),
        `${s.pendingCount} unpaid challans`,
        'accent-amber'
      ),
      buildStatCard(
        'Overdue Amount',
        formatCurrency(s.overdueAmount),
        `${s.overdueCount} past due date`,
        'accent-red'
      )
    );
  } catch {
    grid.appendChild(
      el('div', { className: 'col-span-12 alert alert-error' }, 'Unable to load summary metrics.')
    );
  }

  // Row 2: Main analytics chart (col-span-8) + Status / Quick Actions panel (col-span-4)
  const mainChartCard = el('section', { className: 'card card-full col-span-8' });
  const sideCard = el('section', { className: 'card card-full col-span-4' });

  if (user.role === 'ADMIN') {
    mainChartCard.appendChild(
      el('div', { className: 'card-header' },
        el('div', {},
          el('h2', { className: 'card-title' }, 'Fines by Violation Type'),
          el('p', { className: 'form-hint' }, 'Top violations across all recorded challans')
        ),
        el('a', { className: 'btn btn-secondary btn-sm', href: '/pages/admin-reports.html' }, 'Full Reports')
      )
    );
    try {
      const violRes = await api.get('/api/reports/by-violation');
      const items = (violRes.items || []).slice(0, 6);
      const maxCount = Math.max(1, ...items.map((r) => Number(r.totalFines || 0)));
      const chartList = el('div', { className: 'chart-list' });
      for (const r of items) {
        chartList.appendChild(
          buildChartRow(r.name, `${r.totalFines} fines`, (Number(r.totalFines || 0) / maxCount) * 100)
        );
      }
      mainChartCard.appendChild(chartList);
    } catch {
      mainChartCard.appendChild(el('p', {}, 'Unable to load violation chart data.'));
    }
  } else {
    mainChartCard.appendChild(
      el('div', { className: 'card-header' },
        el('div', {},
          el('h2', { className: 'card-title' }, 'Challan Status Breakdown'),
          el('p', { className: 'form-hint' },
            user.role === 'OFFICER' ? 'Distribution of fines issued under your badge' : 'Status of fines on your linked vehicles'
          )
        )
      )
    );
    if (s && s.totalFines > 0) {
      const total = Number(s.totalFines);
      mainChartCard.appendChild(
        el('div', { className: 'chart-list' },
          buildChartRow('Paid', `${s.paidCount} (${Math.round((s.paidCount / total) * 100)}%)`, (s.paidCount / total) * 100, 'green'),
          buildChartRow('Pending (On Time)', `${Math.max(0, s.pendingCount - s.overdueCount)}`, (Math.max(0, s.pendingCount - s.overdueCount) / total) * 100, 'amber'),
          buildChartRow('Overdue', `${s.overdueCount}`, (s.overdueCount / total) * 100, 'red'),
          buildChartRow('Cancelled', `${s.cancelledCount}`, (s.cancelledCount / total) * 100, 'slate')
        )
      );
    } else {
      mainChartCard.appendChild(renderEmptyState('No fines yet', 'Status breakdown will appear once challans are recorded.'));
    }
  }

  // Right side card: Status summary for Admin or Quick Actions for all roles
  sideCard.appendChild(el('h2', { className: 'card-title', style: 'margin-bottom: 0.75rem;' }, 'Quick Actions'));
  const actionsWrap = el('div', { style: 'display: flex; flex-direction: column; gap: 0.6rem;' });
  if (user.role === 'ADMIN') {
    if (s && s.totalFines > 0) {
      const total = Number(s.totalFines);
      sideCard.appendChild(
        el('div', { className: 'chart-list', style: 'margin-bottom: 1rem;' },
          buildChartRow('Paid', `${s.paidCount}`, (s.paidCount / total) * 100, 'green'),
          buildChartRow('Pending', `${s.pendingCount}`, (s.pendingCount / total) * 100, 'amber'),
          buildChartRow('Overdue', `${s.overdueCount}`, (s.overdueCount / total) * 100, 'red'),
          buildChartRow('Cancelled', `${s.cancelledCount}`, (s.cancelledCount / total) * 100, 'slate')
        )
      );
    }
    actionsWrap.append(
      el('a', { className: 'btn btn-primary btn-block', href: '/pages/admin-fines.html' }, 'Review All Fines'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/admin-officers.html' }, 'Manage Officers'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/admin-violations.html' }, 'Violation Types'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/admin-reports.html' }, 'Reports & CSV Export')
    );
  } else if (user.role === 'OFFICER') {
    actionsWrap.append(
      el('a', { className: 'btn btn-primary btn-block', href: '/pages/officer-issue-fine.html' }, '+ Issue New Fine'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/officer-fines.html' }, 'View Issued Fines'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/profile.html' }, 'View Profile')
    );
  } else {
    actionsWrap.append(
      el('a', { className: 'btn btn-primary btn-block', href: '/pages/owner-payment.html' }, 'View & Pay Fines'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/owner-vehicles.html' }, 'Link / Manage Vehicles'),
      el('a', { className: 'btn btn-secondary btn-block', href: '/pages/profile.html' }, 'View Profile')
    );
  }
  sideCard.appendChild(actionsWrap);

  grid.append(mainChartCard, sideCard);

  // Row 3: Recent activity table (col-span-12)
  const viewAllHref = user.role === 'ADMIN'
    ? '/pages/admin-fines.html'
    : (user.role === 'OFFICER' ? '/pages/officer-fines.html' : '/pages/owner-payment.html');

  const recentCard = el('section', { className: 'card col-span-12' },
    el('div', { className: 'card-header' },
      el('div', {},
        el('h2', { className: 'card-title' }, 'Recent Activity'),
        el('p', { className: 'form-hint' }, `Latest challans visible to ${roleLabel(user.role)}`)
      ),
      el('a', { className: 'btn btn-secondary btn-sm', href: viewAllHref }, 'View All')
    )
  );

  try {
    const finesRes = await api.get('/api/fines?page=1&pageSize=6');
    const items = finesRes.items || [];
    if (items.length === 0) {
      recentCard.appendChild(
        renderEmptyState(
          'No recent activity',
          user.role === 'OWNER'
            ? 'Link your vehicle in My Vehicles to check for any pending challans.'
            : 'Recent fines will appear here once issued.'
        )
      );
    } else {
      const tbody = el('tbody', {});
      for (const f of items) {
        const actions = el('div', { className: 'table-actions' },
          el('button', {
            className: 'btn btn-secondary btn-sm',
            type: 'button',
            onClick: () => openFineDetailsModal(f),
          }, 'Details'),
          (user.role === 'OWNER' && f.status === 'PENDING')
            ? el('a', {
                className: 'btn btn-primary btn-sm',
                href: `/pages/owner-payment.html?fineId=${encodeURIComponent(f.id)}`,
              }, 'Pay')
            : null,
          f.paymentId
            ? el('a', {
                className: 'btn btn-secondary btn-sm',
                href: `/pages/receipt.html?paymentId=${encodeURIComponent(f.paymentId)}`,
              }, 'Receipt')
            : null
        );
        tbody.appendChild(
          el('tr', {},
            el('td', { className: 'mono' }, el('strong', {}, f.challanNumber)),
            el('td', { className: 'mono' }, f.vehicleNumber),
            el('td', {}, f.violationName),
            el('td', {}, formatDate(f.dueDate)),
            el('td', { className: 'text-right' }, el('strong', {}, formatCurrency(f.amount))),
            el('td', {}, renderFineStatusBadge(f)),
            el('td', {}, actions)
          )
        );
      }
      recentCard.appendChild(
        el('div', { className: 'table-wrap' },
          el('table', { className: 'data-table' },
            el('thead', {},
              el('tr', {},
                el('th', {}, 'Challan #'),
                el('th', {}, 'Vehicle'),
                el('th', {}, 'Violation'),
                el('th', {}, 'Due Date'),
                el('th', { className: 'text-right' }, 'Amount'),
                el('th', {}, 'Status'),
                el('th', {}, 'Actions')
              )
            ),
            tbody
          )
        )
      );
    }
  } catch {
    recentCard.appendChild(el('div', { className: 'alert alert-error' }, 'Unable to load recent activity.'));
  }

  grid.appendChild(recentCard);

  renderAppShell({
    user,
    pageTitle: titleForRole(user.role),
    activePath: window.location.pathname,
    contentEl: grid,
  });
})();
