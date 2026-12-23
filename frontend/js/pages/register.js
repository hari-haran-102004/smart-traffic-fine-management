import { api } from '../core/api.js';
import { dashboardPathForRole, fetchCurrentUser } from '../core/auth.js';
import { clearAlert, showAlert, wirePasswordToggles } from '../core/dom.js';
import {
  normalizePhone,
  setFieldError,
  validateEmail,
  validateFullName,
  validatePasswordStrength,
  validatePhone,
} from '../core/validate.js';

wirePasswordToggles();

const form = document.getElementById('register-form');
const alertBox = document.getElementById('register-alert');
const submitBtn = document.getElementById('register-submit');

const fullNameInput = document.getElementById('fullName');
const emailInput = document.getElementById('email');
const phoneInput = document.getElementById('phone');
const passwordInput = document.getElementById('password');
const confirmInput = document.getElementById('confirmPassword');

fetchCurrentUser().then((user) => {
  if (user) {
    window.location.replace(
      user.mustChangePassword ? '/pages/change-password.html' : dashboardPathForRole(user.role)
    );
  }
});

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  clearAlert(alertBox);

  const okName = setFieldError(fullNameInput, document.getElementById('fullName-error'), validateFullName(fullNameInput.value));
  const okEmail = setFieldError(emailInput, document.getElementById('email-error'), validateEmail(emailInput.value));
  const okPhone = setFieldError(phoneInput, document.getElementById('phone-error'), validatePhone(phoneInput.value));
  const okPwd = setFieldError(passwordInput, document.getElementById('password-error'), validatePasswordStrength(passwordInput.value));
  const confirmErr = !confirmInput.value
    ? 'Please confirm your password.'
    : (passwordInput.value !== confirmInput.value ? 'Passwords do not match.' : '');
  const okConfirm = setFieldError(confirmInput, document.getElementById('confirmPassword-error'), confirmErr);

  if (!okName || !okEmail || !okPhone || !okPwd || !okConfirm) return;

  submitBtn.disabled = true;
  submitBtn.textContent = 'Creating account…';
  try {
    await api.post('/api/auth/register', {
      fullName: fullNameInput.value.trim(),
      email: emailInput.value.trim(),
      phone: normalizePhone(phoneInput.value),
      password: passwordInput.value,
      confirmPassword: confirmInput.value,
    });
    window.location.replace('/pages/owner-dashboard.html');
  } catch (err) {
    showAlert(alertBox, err.message || 'Registration failed.', 'error');
    submitBtn.disabled = false;
    submitBtn.textContent = 'Create Account';
  }
});
