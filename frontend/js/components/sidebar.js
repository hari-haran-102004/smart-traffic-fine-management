/**
 * Shared responsive sidebar dashboard shell with grouped navigation,
 * inline SVG icons, and top-right user menu dropdown.
 */
import { api } from '../core/api.js';
import { el } from '../core/dom.js';
import { dashboardPathForRole, logoutAndRedirect, roleLabel } from '../core/auth.js';

const SVG_NS = 'http://www.w3.org/2000/svg';

function icon(name) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('fill', 'none');
  svg.setAttribute('stroke', 'currentColor');
  svg.setAttribute('stroke-width', '2');
  svg.setAttribute('stroke-linecap', 'round');
  svg.setAttribute('stroke-linejoin', 'round');
  svg.setAttribute('aria-hidden', 'true');

  const paths = {
    dashboard: ['M3 13h8V3H3z', 'M13 21h8V11h-8z', 'M13 3h8v4h-8z', 'M3 21h8v-4H3z'],
    fines: ['M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z', 'M14 2v6h6', 'M8 13h8', 'M8 17h5'],
    plus: ['M12 5v14', 'M5 12h14'],
    car: ['M5 17h14l-1.5-6h-11z', 'M3 17v2a1 1 0 0 0 1 1h2', 'M18 20h2a1 1 0 0 0 1-1v-2', 'M7 17h.01', 'M17 17h.01'],
    users: ['M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2', 'M9 7a4 4 0 1 0 0 8 4 4 0 0 0 0-8z', 'M23 21v-2a4 4 0 0 0-3-3.87'],
    tag: ['M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z', 'M7 7h.01'],
    camera: ['M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z', 'M12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8z'],
    chart: ['M18 20V10', 'M12 20V4', 'M6 20v-6'],
    user: ['M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2', 'M12 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8z'],
    lock: ['M19 11H5a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7a2 2 0 0 0-2-2z', 'M7 11V7a5 5 0 0 1 10 0v4'],
    logout: ['M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4', 'M16 17l5-5-5-5', 'M21 12H9'],
    menu: ['M3 6h18', 'M3 12h18', 'M3 18h18'],
    chevron: ['M6 9l6 6 6-6'],
    bell: ['M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9', 'M13.73 21a2 2 0 0 1-3.46 0'],
  };

  for (const d of (paths[name] || paths.dashboard)) {
    const p = document.createElementNS(SVG_NS, 'path');
    p.setAttribute('d', d);
    svg.appendChild(p);
  }
  return svg;
}

function getInitials(name) {
  const parts = (name || 'U').trim().split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

function navItemsForRole(role) {
  const dashboardHref = dashboardPathForRole(role);
  const items = [
    { label: 'Dashboard', href: dashboardHref, section: 'Overview', icon: 'dashboard' },
  ];

  if (role === 'ADMIN') {
    items.push(
      { label: 'All Fines', href: '/pages/admin-fines.html', section: 'Operations', icon: 'fines' },
      { label: 'Capture Review', href: '/pages/capture-review.html', section: 'Operations', icon: 'camera' },
      { label: 'Camera Simulator', href: '/pages/camera-simulator.html', section: 'Operations', icon: 'plus' },
      { label: 'Officers', href: '/pages/admin-officers.html', section: 'Management', icon: 'users' },
      { label: 'Violation Types', href: '/pages/admin-violations.html', section: 'Management', icon: 'tag' },
      { label: 'IoT Devices', href: '/pages/admin-devices.html', section: 'Management', icon: 'camera' },
      { label: 'Reports & CSV', href: '/pages/admin-reports.html', section: 'Reports', icon: 'chart' }
    );
  } else if (role === 'OFFICER') {
    items.push(
      { label: 'Issue Fine', href: '/pages/officer-issue-fine.html', section: 'Operations', icon: 'plus' },
      { label: 'Issued Fines', href: '/pages/officer-fines.html', section: 'Operations', icon: 'fines' },
      { label: 'Capture Review', href: '/pages/capture-review.html', section: 'Operations', icon: 'camera' },
      { label: 'Camera Simulator', href: '/pages/camera-simulator.html', section: 'Operations', icon: 'camera' }
    );
  } else if (role === 'OWNER') {
    items.push(
      { label: 'My Vehicles', href: '/pages/owner-vehicles.html', section: 'Operations', icon: 'car' },
      { label: 'Fines & Payments', href: '/pages/owner-payment.html', section: 'Operations', icon: 'fines' }
    );
  }
  return items;
}

export function renderAppShell({ user, pageTitle, activePath, contentEl }) {
  const shell = document.getElementById('app-shell');
  if (!shell) return;

  const sidebar = el('aside', { className: 'sidebar', id: 'sidebar' });
  const backdrop = el('div', { className: 'sidebar-backdrop', id: 'sidebar-backdrop' });

  const brand = el('a', { className: 'sidebar-brand', href: dashboardPathForRole(user.role) },
    el('span', { className: 'brand-mark light' }, 'TF'),
    el('span', {}, 'TrafficFine Portal')
  );

  const nav = el('nav', { className: 'sidebar-nav', 'aria-label': 'Primary' });
  let lastSection = '';
  for (const item of navItemsForRole(user.role)) {
    if (item.section !== lastSection) {
      lastSection = item.section;
      nav.appendChild(el('div', { className: 'sidebar-section-label' }, item.section));
    }
    const isActive = activePath === item.href;
    nav.appendChild(el('a', {
      className: `sidebar-link${isActive ? ' active' : ''}`,
      href: item.href,
      'aria-current': isActive ? 'page' : false,
    }, icon(item.icon), el('span', {}, item.label)));
  }

  const footer = el('div', { className: 'sidebar-footer' },
    user.badgeNumber ? `Badge: ${user.badgeNumber}` : 'Traffic Fine Management'
  );

  sidebar.append(brand, nav, footer);

  const closeDrawer = () => {
    sidebar.classList.remove('open');
    backdrop.classList.remove('open');
  };
  const toggleDrawer = () => {
    sidebar.classList.toggle('open');
    backdrop.classList.toggle('open');
  };
  backdrop.addEventListener('click', closeDrawer);

  // Top-right user menu dropdown (Profile, Change Password, Sign Out)
  const dropdown = el('div', { className: 'user-dropdown hidden', id: 'user-dropdown', role: 'menu' },
    el('div', { className: 'user-dropdown-header' },
      el('div', { style: 'font-weight: 700; font-size: 0.9rem;' }, user.fullName),
      el('div', { className: 'user-dropdown-email' }, user.email)
    ),
    el('a', { className: 'user-dropdown-item', href: '/pages/profile.html', role: 'menuitem' },
      icon('user'), el('span', {}, 'Profile')
    ),
    el('a', { className: 'user-dropdown-item', href: '/pages/change-password.html', role: 'menuitem' },
      icon('lock'), el('span', {}, 'Change Password')
    ),
    el('div', { className: 'user-dropdown-divider' }),
    el('button', {
      className: 'user-dropdown-item danger',
      type: 'button',
      id: 'user-menu-logout',
      role: 'menuitem',
      onClick: () => logoutAndRedirect(),
    }, icon('logout'), el('span', {}, 'Sign Out'))
  );

  const menuBtn = el('button', {
    className: 'user-menu-btn',
    type: 'button',
    id: 'user-menu-btn',
    'aria-haspopup': 'true',
    'aria-expanded': 'false',
    onClick: (e) => {
      e.stopPropagation();
      const willOpen = dropdown.classList.contains('hidden');
      dropdown.classList.toggle('hidden', !willOpen);
      menuBtn.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
    },
  },
    el('span', { className: 'user-avatar' }, getInitials(user.fullName)),
    el('span', { className: 'user-menu-meta' },
      el('span', { className: 'user-menu-name' }, user.fullName),
      el('span', { className: 'user-menu-role' }, roleLabel(user.role))
    ),
    icon('chevron')
  );

  document.addEventListener('click', (e) => {
    if (!dropdown.classList.contains('hidden') && !dropdown.contains(e.target) && !menuBtn.contains(e.target)) {
      dropdown.classList.add('hidden');
      menuBtn.setAttribute('aria-expanded', 'false');
    }
  });

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      dropdown.classList.add('hidden');
      menuBtn.setAttribute('aria-expanded', 'false');
      closeDrawer();
    }
  });

  const userMenu = el('div', { className: 'user-menu' }, menuBtn, dropdown);

  // Top-right in-app notification bell
  const notifBadge = el('span', { className: 'notif-badge hidden', id: 'notif-badge' }, '0');
  const notifList = el('div', { className: 'notif-list', id: 'notif-list' },
    el('div', { className: 'notif-empty' }, 'No notifications yet.')
  );
  const markAllBtn = el('button', {
    className: 'btn btn-ghost btn-sm',
    type: 'button',
    onClick: async (e) => {
      e.stopPropagation();
      try {
        await api.patch('/api/notifications/read-all', {});
        await refreshNotifications();
      } catch {
        // ignore transient error
      }
    },
  }, 'Mark all read');

  const notifDropdown = el('div', { className: 'notif-dropdown hidden', id: 'notif-dropdown' },
    el('div', { className: 'notif-header' }, el('span', {}, 'Notifications'), markAllBtn),
    notifList
  );

  const notifBtn = el('button', {
    className: 'notif-btn',
    type: 'button',
    id: 'notif-btn',
    'aria-label': 'Notifications',
    onClick: async (e) => {
      e.stopPropagation();
      dropdown.classList.add('hidden');
      menuBtn.setAttribute('aria-expanded', 'false');
      const willOpen = notifDropdown.classList.contains('hidden');
      notifDropdown.classList.toggle('hidden', !willOpen);
      if (willOpen) await refreshNotifications();
    },
  }, icon('bell'), notifBadge);

  async function refreshNotifications() {
    try {
      const data = await api.get('/api/notifications?limit=15');
      const unread = Number(data.unreadCount || 0);
      notifBadge.textContent = unread > 99 ? '99+' : String(unread);
      notifBadge.classList.toggle('hidden', unread <= 0);

      const items = data.items || [];
      notifList.innerHTML = '';
      if (items.length === 0) {
        notifList.appendChild(el('div', { className: 'notif-empty' }, 'No notifications yet.'));
        return;
      }
      for (const n of items) {
        notifList.appendChild(
          el('button', {
            type: 'button',
            className: `notif-item${n.isRead ? '' : ' unread'}`,
            onClick: async () => {
              if (!n.isRead) {
                try { await api.patch(`/api/notifications/${n.id}/read`, {}); } catch { /* ignore */ }
              }
              notifDropdown.classList.add('hidden');
              if (n.relatedFineId && user.role === 'OWNER') {
                window.location.href = `/pages/owner-payment.html?fineId=${encodeURIComponent(n.relatedFineId)}`;
              } else {
                refreshNotifications();
              }
            },
          },
            el('div', { className: 'notif-title' }, n.title),
            el('div', { className: 'notif-msg' }, n.message)
          )
        );
      }
    } catch {
      // keep bell quiet if offline
    }
  }

  document.addEventListener('click', (e) => {
    if (!notifDropdown.classList.contains('hidden') && !notifDropdown.contains(e.target) && !notifBtn.contains(e.target)) {
      notifDropdown.classList.add('hidden');
    }
  });

  const notifMenu = el('div', { className: 'notif-menu' }, notifBtn, notifDropdown);

  const topbar = el('header', { className: 'topbar' },
    el('div', { className: 'topbar-left' },
      el('button', {
        className: 'mobile-menu-btn',
        type: 'button',
        'aria-label': 'Toggle navigation',
        onClick: toggleDrawer,
      }, icon('menu')),
      el('h1', { className: 'topbar-title' }, pageTitle)
    ),
    el('div', { className: 'topbar-right', id: 'topbar-right' },
      notifMenu,
      userMenu
    )
  );

  const contentWrap = el('main', { className: 'content' }, contentEl);
  const main = el('div', { className: 'app-main' }, topbar, contentWrap);

  shell.innerHTML = '';
  shell.append(backdrop, sidebar, main);

  refreshNotifications();
}
