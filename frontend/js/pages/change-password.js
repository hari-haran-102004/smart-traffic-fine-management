import { api } from '../core/api.js';
import { dashboardPathForRole, logoutAndRedirect, requireAuth } from '../core/auth.js';
import { clearAlert, showAlert, wirePasswordToggles } from '../core/dom.js';
import { setFieldError, validatePasswordStrength } from '../core/validate.js';

wirePasswordToggles();

const logoutBtn = document.getElementById('logout-btn');
const backLink = document.getElementById('back-dashboard-link');
const mustChangeBanner = document.getElementById('must-change-banner');
const alertBox = document.getElementById('pwd-alert');
const form = document.getElementById('change-password-form');
const submitBtn = document.getElementById('pwd-submit');

const currentInput = document.getElementById('currentPassword');
const newInput = document.getElementById('newPassword');
const confirmInput = document.getElementById('confirmPassword');

let activeUser = null;

logoutBtn.addEventListener('click', () => logoutAndRedirect());

(async () => {
  activeUser = await requireAuth([], { allowMustChangePassword: true });
  if (!activeUser) return;

  if (activeUser.mustChangePassword) {
    mustChangeBanner.classList.remove('hidden');
  } else {
    backLink.href = dashboardPathForRole(activeUser.role);
    backLink.classList.remove('hidden');
  }
})();

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  if (!activeUser) return;
  clearAlert(alertBox);

  const curErr = currentInput.value ? '' : 'Current password is required.';
  let newErr = validatePasswordStrength(newInput.value, 'New password');
  if (!newErr && newInput.value === currentInput.value) {
    newErr = 'New password must be different from your current password.';
  }
  const confErr = !confirmInput.value
    ? 'Please confirm your new password.'
    : (newInput.value !== confirmInput.value ? 'Passwords do not match.' : '');

  const okCur = setFieldError(currentInput, document.getElementById('currentPassword-error'), curErr);
  const okNew = setFieldError(newInput, document.getElementById('newPassword-error'), newErr);
  const okConf = setFieldError(confirmInput, document.getElementById('confirmPassword-error'), confErr);
  if (!okCur || !okNew || !okConf) return;

  submitBtn.disabled = true;
  submitBtn.textContent = 'Updating…';
  try {
    const data = await api.post('/api/auth/change-password', {
      currentPassword: currentInput.value,
      newPassword: newInput.value,
      confirmPassword: confirmInput.value,
    });
    const updatedUser = data.user || activeUser;
    showAlert(alertBox, 'Password updated successfully. Redirecting to your dashboard…', 'success');
    setTimeout(() => {
      window.location.replace(dashboardPathForRole(updatedUser.role));
    }, 800);
  } catch (err) {
    showAlert(alertBox, err.message || 'Unable to change password.', 'error');
    submitBtn.disabled = false;
    submitBtn.textContent = 'Update Password';
  }
});
