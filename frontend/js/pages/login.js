import { api } from '../core/api.js';
import { dashboardPathForRole, fetchCurrentUser } from '../core/auth.js';
import { clearAlert, showAlert, wirePasswordToggles } from '../core/dom.js';
import { setFieldError, validateEmail } from '../core/validate.js';

wirePasswordToggles();

const form = document.getElementById('login-form');
const emailInput = document.getElementById('email');
const passwordInput = document.getElementById('password');
const emailError = document.getElementById('email-error');
const passwordError = document.getElementById('password-error');
const alertBox = document.getElementById('login-alert');
const submitBtn = document.getElementById('login-submit');

// If already signed in, redirect straight to the appropriate page
fetchCurrentUser().then((user) => {
  if (!user) return;
  if (user.mustChangePassword) {
    window.location.replace('/pages/change-password.html');
  } else {
    window.location.replace(dashboardPathForRole(user.role));
  }
});

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  clearAlert(alertBox);

  const emailErr = validateEmail(emailInput.value);
  const pwdErr = passwordInput.value ? '' : 'Password is required.';
  const okEmail = setFieldError(emailInput, emailError, emailErr);
  const okPwd = setFieldError(passwordInput, passwordError, pwdErr);
  if (!okEmail || !okPwd) return;

  submitBtn.disabled = true;
  submitBtn.textContent = 'Signing in…';
  try {
    const data = await api.post('/api/auth/login', {
      email: emailInput.value.trim(),
      password: passwordInput.value,
    });
    const user = data.user;
    if (user.mustChangePassword) {
      window.location.replace('/pages/change-password.html');
    } else {
      window.location.replace(dashboardPathForRole(user.role));
    }
  } catch (err) {
    showAlert(alertBox, err.message || 'Sign in failed.', 'error');
    submitBtn.disabled = false;
    submitBtn.textContent = 'Sign In';
  }
});
