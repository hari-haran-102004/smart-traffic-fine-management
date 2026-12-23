import { api } from '../core/api.js';
import { dashboardPathForRole, fetchCurrentUser, logoutAndRedirect } from '../core/auth.js';
import { el } from '../core/dom.js';
import { formatCurrency, renderEmptyState } from '../components/ui.js';

async function loadHealth() {
  const badge = document.getElementById('health-status');
  const stats = document.getElementById('hero-stats');
  try {
    const data = await api.get('/api/health');
    badge.className = 'badge badge-success';
    badge.textContent = `Server ${data.status} · Database ${data.database}`;

    const rows = [
      ['Registered Users', data.counts.users],
      ['Vehicles on Record', data.counts.vehicles],
      ['Violation Types', data.counts.violationTypes],
      ['Total Challans', data.counts.fines],
    ];
    stats.innerHTML = '';
    for (const [label, value] of rows) {
      stats.appendChild(
        el('div', { className: 'hero-stat-row' },
          el('span', {}, label),
          el('strong', {}, String(value))
        )
      );
    }
  } catch {
    badge.className = 'badge badge-danger';
    badge.textContent = 'Server Unavailable';
  }
}

async function updateNavForSession() {
  const user = await fetchCurrentUser();
  if (!user) return;

  const target = user.mustChangePassword
    ? '/pages/change-password.html'
    : dashboardPathForRole(user.role);

  const nav = document.getElementById('nav-actions');
  nav.innerHTML = '';
  nav.append(
    el('a', { className: 'btn btn-primary', href: target }, 'Go to Dashboard'),
    el('button', {
      className: 'btn btn-secondary',
      type: 'button',
      onClick: () => logoutAndRedirect(),
    }, 'Sign Out')
  );

  const heroActions = document.getElementById('hero-actions');
  heroActions.innerHTML = '';
  heroActions.append(
    el('a', { className: 'btn btn-primary btn-lg', href: target },
      user.mustChangePassword ? 'Change Password Required' : `Open ${user.role} Dashboard`
    )
  );
}

async function loadPublicFees() {
  const container = document.getElementById('public-fees-container');
  if (!container) return;
  try {
    const data = await api.get('/api/violation-types?pageSize=50');
    const items = data.items || [];
    container.innerHTML = '';
    if (items.length === 0) {
      container.appendChild(renderEmptyState('No active violations', 'No violation fee entries are currently published.'));
      return;
    }
    const tbody = el('tbody', {});
    for (const vt of items) {
      tbody.appendChild(
        el('tr', {},
          el('td', { className: 'mono' }, vt.code),
          el('td', {}, el('strong', {}, vt.name)),
          el('td', {}, vt.description || '—'),
          el('td', { className: 'text-right' }, el('strong', {}, formatCurrency(vt.fineAmount)))
        )
      );
    }
    container.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Code'),
              el('th', {}, 'Violation'),
              el('th', {}, 'Description'),
              el('th', { className: 'text-right' }, 'Fine Amount')
            )
          ),
          tbody
        )
      )
    );
  } catch {
    container.innerHTML = '';
    container.appendChild(el('div', { className: 'alert alert-error' }, 'Unable to load the fine schedule right now.'));
  }
}

loadHealth();
updateNavForSession();
loadPublicFees();
