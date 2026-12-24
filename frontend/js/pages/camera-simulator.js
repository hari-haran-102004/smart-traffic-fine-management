import { api } from '../core/api.js';
import { requireAuth } from '../core/auth.js';
import { clearAlert, el, showAlert } from '../core/dom.js';
import { renderAppShell } from '../components/sidebar.js';
import { createEvidenceImage, formatDateTime, renderEmptyState, renderLoadingState, showToast } from '../components/ui.js';

let devices = [];
let violations = [];
let mediaStream = null;
let capturedDataUrl = null;
let capturedMime = 'image/jpeg';
let recentArea = null;

function toLocalDateTimeInput(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function stopWebcam() {
  if (mediaStream) {
    mediaStream.getTracks().forEach((t) => t.stop());
    mediaStream = null;
  }
}

async function loadRecentCaptures() {
  recentArea.innerHTML = '';
  recentArea.appendChild(renderLoadingState('Loading recent captures…'));
  try {
    const data = await api.get('/api/iot/captures?page=1&pageSize=6');
    const items = data.items || [];
    recentArea.innerHTML = '';
    if (items.length === 0) {
      recentArea.appendChild(renderEmptyState('No captures yet', 'Upload a photo above to queue your first capture.'));
      return;
    }
    const tbody = el('tbody', {});
    for (const c of items) {
      const statusCls = c.status === 'APPROVED' ? 'badge-success' : (c.status === 'REJECTED' ? 'badge-danger' : 'badge-warning');
      tbody.appendChild(
        el('tr', {},
          el('td', {},
            createEvidenceImage(
              c.imageUrl,
              `Capture ${c.id}`,
              'width: 68px; height: 48px; object-fit: cover; border-radius: 6px; border: 1px solid var(--border);',
              true
            )
          ),
          el('td', {},
            el('strong', {}, c.deviceName),
            el('div', { className: 'form-hint' }, c.deviceLocation)
          ),
          el('td', { className: 'mono' }, c.violationCode),
          el('td', {}, formatDateTime(c.capturedAt)),
          el('td', {}, el('span', { className: `badge ${statusCls}` }, c.status)),
          el('td', { className: 'mono' }, c.reviewedPlate || c.ocrPlate || 'Pending review')
        )
      );
    }
    recentArea.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Photo'),
              el('th', {}, 'Device'),
              el('th', {}, 'Violation'),
              el('th', {}, 'Captured At'),
              el('th', {}, 'Status'),
              el('th', {}, 'Plate')
            )
          ),
          tbody
        )
      )
    );
  } catch (err) {
    recentArea.innerHTML = '';
    recentArea.appendChild(el('div', { className: 'alert alert-error' }, err.message || 'Unable to load captures.'));
  }
}

(async () => {
  const user = await requireAuth(['ADMIN', 'OFFICER']);
  if (!user) return;

  try {
    const [devRes, vtRes] = await Promise.all([
      api.get('/api/devices'),
      api.get('/api/violation-types?pageSize=100'),
    ]);
    devices = (devRes.items || []).filter((d) => d.active);
    violations = vtRes.items || [];
  } catch {
    devices = [];
    violations = [];
  }

  const alertBox = el('div', { className: 'alert hidden', role: 'alert' });
  const deviceSelect = el('select', { className: 'form-select', id: 'sim-device' },
    el('option', { value: '' }, devices.length ? 'Select camera device…' : 'No active devices — ask Admin to register one'),
    ...devices.map((d) =>
      el('option', { value: String(d.id) }, `${d.name} (${d.location})`)
    )
  );
  const vtSelect = el('select', { className: 'form-select', id: 'sim-vt' },
    el('option', { value: '' }, 'Use device default violation…'),
    ...violations.map((vt) =>
      el('option', { value: vt.code }, `${vt.name} (${vt.code})`)
    )
  );
  const timeInput = el('input', {
    className: 'form-input',
    type: 'datetime-local',
    id: 'sim-time',
    value: toLocalDateTimeInput(new Date()),
  });

  deviceSelect.addEventListener('change', () => {
    const dev = devices.find((d) => String(d.id) === deviceSelect.value);
    if (dev) vtSelect.value = dev.defaultViolationCode;
  });

  const videoEl = el('video', {
    autoplay: 'autoplay',
    playsinline: 'playsinline',
    className: 'hidden',
    style: 'width: 100%; max-height: 300px; border-radius: var(--radius-sm); background: #000;',
  });
  const previewImg = el('img', {
    alt: 'Capture preview',
    className: 'hidden',
    style: 'width: 100%; max-height: 300px; object-fit: contain; border-radius: var(--radius-sm); border: 1px solid var(--border); background: #f8fafc;',
  });
  const placeholder = el('div', {
    style: 'padding: 2.5rem 1rem; text-align: center; border: 2px dashed var(--border-strong); border-radius: var(--radius-sm); color: var(--text-muted);',
  }, 'Start laptop webcam or choose a JPEG/PNG image file below.');

  const fileInput = el('input', {
    type: 'file',
    accept: 'image/jpeg,image/png',
    id: 'sim-file',
    className: 'form-input',
  });
  fileInput.addEventListener('change', () => {
    const file = fileInput.files && fileInput.files[0];
    if (!file) return;
    if (!['image/jpeg', 'image/png'].includes(file.type)) {
      showAlert(alertBox, 'Please choose a JPEG or PNG image file.', 'error');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      showAlert(alertBox, 'File size exceeds 5 MB limit.', 'error');
      return;
    }
    clearAlert(alertBox);
    stopWebcam();
    videoEl.classList.add('hidden');
    const reader = new FileReader();
    reader.onload = () => {
      capturedDataUrl = String(reader.result);
      capturedMime = file.type;
      previewImg.src = capturedDataUrl;
      previewImg.classList.remove('hidden');
      placeholder.classList.add('hidden');
    };
    reader.readAsDataURL(file);
  });

  const snapBtn = el('button', {
    className: 'btn btn-secondary hidden',
    type: 'button',
    onClick: () => {
      if (!videoEl.videoWidth) return;
      const canvas = document.createElement('canvas');
      canvas.width = videoEl.videoWidth;
      canvas.height = videoEl.videoHeight;
      canvas.getContext('2d').drawImage(videoEl, 0, 0);
      capturedDataUrl = canvas.toDataURL('image/jpeg', 0.9);
      capturedMime = 'image/jpeg';
      previewImg.src = capturedDataUrl;
      previewImg.classList.remove('hidden');
      videoEl.classList.add('hidden');
      placeholder.classList.add('hidden');
      snapBtn.classList.add('hidden');
      stopWebcam();
    },
  }, 'Take Snapshot');

  const startCamBtn = el('button', {
    className: 'btn btn-secondary',
    type: 'button',
    onClick: async () => {
      clearAlert(alertBox);
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        showAlert(alertBox, 'Webcam API is not available in this browser. Please upload a JPEG/PNG image file instead.', 'warning');
        return;
      }
      try {
        stopWebcam();
        mediaStream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
        videoEl.srcObject = mediaStream;
        videoEl.classList.remove('hidden');
        previewImg.classList.add('hidden');
        placeholder.classList.add('hidden');
        snapBtn.classList.remove('hidden');
      } catch {
        showAlert(alertBox, 'Could not access webcam. Allow camera permission or upload an image file.', 'warning');
      }
    },
  }, 'Start Webcam');

  const uploadBtn = el('button', {
    className: 'btn btn-primary btn-lg btn-block',
    type: 'button',
    onClick: async () => {
      clearAlert(alertBox);
      if (!deviceSelect.value) {
        showAlert(alertBox, 'Please select a registered camera device.', 'error');
        return;
      }
      if (!capturedDataUrl) {
        showAlert(alertBox, 'Capture a webcam snapshot or select an image file first.', 'error');
        return;
      }
      uploadBtn.disabled = true;
      uploadBtn.textContent = 'Uploading…';
      try {
        const res = await api.post('/api/iot/simulator-upload', {
          deviceId: Number(deviceSelect.value),
          violationCode: vtSelect.value || '',
          capturedAt: timeInput.value,
          contentType: capturedMime,
          imageBase64: capturedDataUrl,
        });
        showToast(res.message || 'Capture queued for review.');
        showAlert(alertBox, `Capture #${res.capture.id} uploaded and queued for officer review.`, 'success');
        capturedDataUrl = null;
        fileInput.value = '';
        previewImg.classList.add('hidden');
        placeholder.classList.remove('hidden');
        timeInput.value = toLocalDateTimeInput(new Date());
        loadRecentCaptures();
      } catch (err) {
        showAlert(alertBox, err.message || 'Upload failed.', 'error');
      } finally {
        uploadBtn.disabled = false;
        uploadBtn.textContent = 'Upload Simulated Capture';
      }
    },
  }, 'Upload Simulated Capture');

  window.addEventListener('beforeunload', stopWebcam);

  recentArea = el('div', {});

  const grid = el('div', { className: 'grid-12' },
    el('section', { className: 'card col-span-6' },
      el('h2', { className: 'card-title', style: 'margin-bottom: 0.4rem;' }, 'Capture Settings'),
      el('div', { className: 'alert alert-info', style: 'margin-top: 0.5rem;' },
        'Note: Neither this simulator nor the ESP32-CAM detects violations by itself. The violation type comes from the device/trigger setting you choose here.'
      ),
      alertBox,
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'sim-device' }, 'Simulated Camera Device'),
        deviceSelect
      ),
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'sim-vt' }, 'Trigger Violation Type'),
        vtSelect
      ),
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'sim-time' }, 'Capture Timestamp'),
        timeInput
      ),
      uploadBtn
    ),
    el('section', { className: 'card col-span-6' },
      el('div', { className: 'card-header' },
        el('h2', { className: 'card-title' }, 'Image Source'),
        el('div', { className: 'table-actions' }, startCamBtn, snapBtn)
      ),
      videoEl,
      previewImg,
      placeholder,
      el('div', { className: 'form-group', style: 'margin-top: 1rem; margin-bottom: 0;' },
        el('label', { className: 'form-label', for: 'sim-file' }, 'Or upload a JPEG/PNG photo (max 5 MB)'),
        fileInput
      )
    ),
    el('section', { className: 'card col-span-12' },
      el('h2', { className: 'card-title', style: 'margin-bottom: 0.75rem;' }, 'Recent Captures'),
      recentArea
    )
  );

  renderAppShell({
    user,
    pageTitle: 'Camera Simulator',
    activePath: '/pages/camera-simulator.html',
    contentEl: grid,
  });

  loadRecentCaptures();
})();
