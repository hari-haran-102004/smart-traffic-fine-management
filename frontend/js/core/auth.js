/**
 * Client-side authentication & role navigation helpers.
 */
import { api } from './api.js';

export function dashboardPathForRole(role) {
  switch (role) {
    case 'ADMIN': return '/pages/admin-dashboard.html';
    case 'OFFICER': return '/pages/officer-dashboard.html';
    case 'OWNER': return '/pages/owner-dashboard.html';
    default: return '/pages/login.html';
  }
}

export function roleLabel(role) {
  switch (role) {
    case 'ADMIN': return 'Administrator';
    case 'OFFICER': return 'Traffic Officer';
    case 'OWNER': return 'Vehicle Owner';
    default: return role || '';
  }
}

export async function fetchCurrentUser() {
  try {
    const data = await api.get('/api/auth/me');
    return data.user || null;
  } catch {
    return null;
  }
}

/**
 * Enforces authentication, mandatory password change, and allowed roles for a page.
 * Returns the authenticated user or null (after redirecting).
 */
export async function requireAuth(allowedRoles = [], options = {}) {
  const { allowMustChangePassword = false } = options;
  const user = await fetchCurrentUser();
  if (!user) {
    window.location.replace('/pages/login.html');
    return null;
  }
  if (!allowMustChangePassword && user.mustChangePassword) {
    window.location.replace('/pages/change-password.html');
    return null;
  }
  if (allowedRoles.length > 0 && !allowedRoles.includes(user.role)) {
    window.location.replace(dashboardPathForRole(user.role));
    return null;
  }
  return user;
}

export async function logoutAndRedirect() {
  try {
    await api.post('/api/auth/logout', {});
  } catch {
    // Redirect even if session was already expired
  }
  window.location.replace('/pages/login.html');
}
