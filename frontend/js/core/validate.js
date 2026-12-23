/**
 * Client-side validation helpers mirroring backend rules.
 */
const EMAIL_RE = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;
const PHONE_RE = /^[0-9]{10}$/;

export function validateEmail(raw) {
  const v = (raw || '').trim();
  if (!v) return 'Email is required.';
  if (!EMAIL_RE.test(v)) return 'Please enter a valid email address.';
  return '';
}

export function normalizePhone(raw) {
  let digits = (raw || '').replace(/[\s\-()+]/g, '');
  if (digits.length === 12 && digits.startsWith('91')) {
    digits = digits.slice(2);
  }
  return digits;
}

export function validatePhone(raw) {
  const v = normalizePhone(raw);
  if (!v) return 'Phone number is required.';
  if (!PHONE_RE.test(v)) return 'Phone number must be a valid 10-digit number.';
  return '';
}

export function validateFullName(raw) {
  const v = (raw || '').trim();
  if (!v) return 'Full name is required.';
  if (v.length > 120) return 'Full name must not exceed 120 characters.';
  return '';
}

export function validatePasswordStrength(password, label = 'Password') {
  if (!password) return `${label} is required.`;
  if (password.length < 8) return `${label} must be at least 8 characters long.`;
  if (!/[A-Za-z]/.test(password) || !/[0-9]/.test(password)) {
    return `${label} must contain at least one letter and one number.`;
  }
  return '';
}

export function setFieldError(inputEl, errorEl, message) {
  if (inputEl) {
    inputEl.classList.toggle('invalid', Boolean(message));
  }
  if (errorEl) {
    errorEl.textContent = message || '';
  }
  return !message;
}
