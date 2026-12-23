import { dashboardPathForRole, requireAuth, roleLabel } from '../core/auth.js';
import { el } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { formatDateTime } from '../components/ui.js';

function getInitials(name) {
  const parts = (name || 'U').trim().split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

function detailItem(label, value) {
  return el('div', { className: 'detail-item' },
    el('dt', {}, label),
    el('dd', {}, value || '—')
  );
}

(async () => {
  const user = await requireAuth([]);
  if (!user) return;

  const roleBadgeClass = user.role === 'ADMIN'
    ? 'badge-admin'
    : (user.role === 'OFFICER' ? 'badge-officer' : 'badge-owner');

  const grid = el('div', { className: 'grid-12' },
    el('section', { className: 'card col-span-8' },
      el('div', { className: 'profile-hero', style: 'margin-bottom: 1.5rem; padding-bottom: 1.25rem; border-bottom: 1px solid var(--border);' },
        el('div', { className: 'profile-avatar-lg' }, getInitials(user.fullName)),
        el('div', {},
          el('h2', { style: 'font-size: 1.35rem; margin-bottom: 0.25rem;' }, user.fullName),
          el('div', { style: 'display: flex; gap: 0.5rem; flex-wrap: wrap; align-items: center;' },
            el('span', { className: `badge ${roleBadgeClass}` }, roleLabel(user.role)),
            el('span', { className: user.active ? 'badge badge-success' : 'badge badge-neutral' },
              user.active ? 'Active' : 'Inactive'
            )
          )
        )
      ),
      el('dl', { className: 'detail-grid' },
        detailItem('Full Name', user.fullName),
        detailItem('Email Address', user.email),
        detailItem('Phone Number', user.phone),
        detailItem('Role', roleLabel(user.role)),
        user.badgeNumber ? detailItem('Badge Number', user.badgeNumber) : null,
        detailItem('Account Created', formatDateTime(user.createdAt))
      )
    ),
    el('section', { className: 'card col-span-4' },
      el('h2', { className: 'card-title', style: 'margin-bottom: 0.5rem;' }, 'Account Security'),
      el('p', { style: 'margin-bottom: 1.1rem;' },
        'Keep your account protected with a strong password. Sessions expire automatically after 2 hours of inactivity.'
      ),
      el('div', { style: 'display: flex; flex-direction: column; gap: 0.65rem;' },
        el('a', { className: 'btn btn-primary btn-block', href: '/pages/change-password.html' }, 'Change Password'),
        el('a', { className: 'btn btn-secondary btn-block', href: dashboardPathForRole(user.role) }, 'Back to Dashboard')
      )
    )
  );

  renderAppShell({
    user,
    pageTitle: 'My Profile',
    activePath: '/pages/profile.html',
    contentEl: grid,
  });
})();
