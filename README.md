# Vehicle Traffic Fine Management System (+ IoT Camera Capture)

A college final-year level web application for issuing, capturing, reviewing, paying, and reporting traffic violation fines (challans). Built strictly with **vanilla technologies** — no Spring, no Hibernate, no frontend frameworks, and no CDN UI libraries:

- **Frontend:** HTML5, CSS3 (12-column responsive grid), vanilla JavaScript (ES modules, Fetch API, inline SVG icons)
- **Backend:** Java 17 (`com.sun.net.httpserver.HttpServer`)
- **Database:** MySQL 8 with plain JDBC (`mysql-connector-j-8.4.0.jar`, auto-downloaded & SHA-256 verified)
- **IoT & OCR:** AI-Thinker ESP32-CAM Arduino sketch (`/iot`), Camera Simulator (webcam/upload), and configurable local **Tesseract OCR**
- **Architecture:** `Handler -> Service -> DAO -> Database` (all SQL strictly inside `backend/src/dao/`)
- **Single Server:** Serves static frontend assets and `/api/*` REST routes on port `8080` (binds `0.0.0.0:8080` for LAN ESP32-CAM access)

---

## Table of Contents

1. [Quick Start & Automated Setup](#quick-start--automated-setup)
2. [Demo Login Accounts](#demo-login-accounts)
3. [Project Structure](#project-structure)
4. [Database Tables, Backups & Safe Migrations](#database-tables-backups--safe-migrations)
5. [Configurable Tesseract OCR Setup](#configurable-tesseract-ocr-setup)
6. [ESP32-CAM Setup & Windows Firewall](#esp32-cam-setup--windows-firewall)
7. [Pages (20 Total)](#pages-20-total)
8. [REST API Reference](#rest-api-reference)
9. [Security & Honest IoT Design](#security--honest-iot-design)
10. [Troubleshooting](#troubleshooting)

---

## Quick Start & Automated Setup

### Prerequisites
- **Java JDK 17 or newer** (`java` and `javac` on `PATH`)
- **MySQL 8** running on port `3306`
- **Optional:** **Tesseract OCR** (if installed, license plates are read automatically; otherwise officers enter plates manually)

### Run the Application
1. Double-click or run **`run.bat`** from `c:\Users\Admin\Downloads\TrafficFine`.
2. `run.bat` automatically checks Java 17+, MySQL, downloads & verifies `mysql-connector-j-8.4.0.jar`, compiles with `javac --release 17`, checks Tesseract OCR, prompts for MySQL credentials on first run (saved to gitignored `config/db.properties`), runs an automated backup before any additive schema migration, starts the server, and opens `http://localhost:8080`.
3. Note the **LAN URL** printed in the server console (e.g. `http://172.16.196.62:8080`) for ESP32-CAM uploads.
4. Close the **"TrafficFine Server"** window to stop the server.

> Restarting `run.bat` **never** deletes, resets, or duplicates your existing data.

---

## Demo Login Accounts

| Role | Name | Email | Password | Phone | Badge # | First-Login Password Change |
| --- | --- | --- | --- | --- | --- | --- |
| **ADMIN** | System Administrator | `admin@trafficfine.local` | `Admin@123` | `9000000001` | — | **Required** |
| **OFFICER** | Arjun Kumar | `officer@trafficfine.local` | `Officer@123` | `9000000002` | `TN-TRF-1001` | **Required** |
| **OWNER** | Priya Nair | `owner@trafficfine.local` | `Owner@123` | `9876543210` | — | Not required |

Seeded sample vehicles: `TN49AB1234` (linked to demo owner), `TN49CD5678` (unlinked, matching phone `9876543210`), `KA01EF9012` (unlinked, different phone `9123456780`).

---

## Project Structure

```text
TrafficFine/
├── frontend/
│   ├── index.html                  # Landing page + live health + fine schedule
│   ├── pages/                      # 19 auth, dashboard, management & IoT pages
│   ├── css/                        # base.css, layout.css (12-col grid + user/notif menus), components.css, print.css
│   └── js/
│       ├── core/                   # api.js, auth.js, dom.js, validate.js
│       ├── components/             # sidebar.js (SVG icons, bell, user dropdown), modal.js, ui.js, fine-details.js
│       └── pages/                  # One ES module per page
├── backend/
│   ├── lib/                        # Auto-downloaded mysql-connector-j-8.4.0.jar
│   ├── out/                        # Compiled .class files (gitignored)
│   └── src/
│       ├── server/                 # Main, AppServer, Router, StaticFileHandler
│       ├── handlers/               # HTTP/JSON handlers
│       ├── services/               # Business rules, TesseractOcrService, RBAC
│       ├── dao/                    # Plain JDBC PreparedStatement queries only
│       ├── model/                  # Domain models
│       └── util/                   # JsonUtil, PasswordUtil, ApiKeyUtil, DatabaseBackupUtil, EvidenceStorageUtil, RateLimiter, CsvUtil, ConfigUtil, Validator, SessionManager, HttpUtil, AppException
├── iot/
│   └── esp32_cam_traffic/
│       ├── esp32_cam_traffic.ino   # AI-Thinker ESP32-CAM Arduino sketch
│       └── config.example.h        # Copy to config.h (gitignored)
├── config/
│   ├── db.properties               # Local DB & OCR config (gitignored)
│   └── db.properties.example       # Template config
├── backups/                        # Automatic pre-migration SQL dumps (gitignored)
├── uploads/evidence/               # Evidence photos outside /frontend (gitignored)
├── run.bat
├── README.md
└── .gitignore
```

---

## Database Tables, Backups & Safe Migrations

Database: **`traffic_fine_db`** (MySQL 8, InnoDB, `utf8mb4`). Monetary columns use `DECIMAL(10,2)`.

- **Automated Backup:** Before any additive schema migration runs, `DatabaseBackupUtil` writes a full SQL snapshot to `backups/traffic_fine_db_backup_YYYYMMDD_HHmmss.sql` (gitignored).
- **Idempotent Migrations:** All new tables use `CREATE TABLE IF NOT EXISTS`, and `fines.capture_id` is added safely via `INFORMATION_SCHEMA` checks.

| Table | Purpose | Key Constraints / Indexes |
| --- | --- | --- |
| `users` | Admin, Officer, Owner accounts | PK `id`, UNIQUE `email` |
| `vehicles` | Registered vehicles & optional owner link | PK `id`, UNIQUE `vehicle_number`, FK `owner_user_id`, indexes on `vehicle_number`, `owner_phone` |
| `violation_types` | Standardized violation catalog & fees | PK `id`, UNIQUE `code` |
| `fines` | Issued traffic challans (`capture_id` nullable FK for IoT evidence) | PK `id`, UNIQUE `challan_number`, FKs to `vehicles`, `violation_types`, `users`, `iot_captures`, indexes on `status`, `due_date`, `violation_time`, `capture_id` |
| `payments` | Simulated payment transactions & receipts | PK `id`, UNIQUE `fine_id`, UNIQUE `receipt_number`, FK `fine_id` |
| `iot_devices` | Registered camera devices & SHA-256 API key hashes | PK `id`, UNIQUE `api_key_hash`, FK `default_violation_type_id` |
| `iot_captures` | Uploaded evidence photos, OCR output & review status | PK `id`, FKs to `iot_devices`, `violation_types`, `users`, `fines`, indexes on `status`, `(device_id, image_sha256)`, `captured_at` |
| `notifications` | In-app owner alerts (fine issued & payment confirmed) | PK `id`, FKs to `users`, `fines`, index on `(user_id, is_read)` |

---

## Configurable Tesseract OCR Setup

Tesseract executable and `tessdata` paths are **fully configurable** in `config/db.properties` (or via environment variables `TF_TESSERACT_PATH` and `TF_TESSDATA_PATH`):

```properties
ocr.tesseract.path=C:\\Users\\Admin\\Downloads\\tesseract.exe
ocr.tessdata.path=C:\\Users\\Admin\\Downloads\\tessdata
```

- If Tesseract is missing or cannot extract a valid Indian plate format (e.g. `TN49AB1234`), the capture is saved cleanly with `ocrStatus = UNAVAILABLE` or `FAILED` and the officer can enter/correct the plate manually during Capture Review.
- `run.bat` checks for Tesseract at startup and prints install instructions (`winget install UB-Mannheim.TesseractOCR`) if not found.

---

## ESP32-CAM Setup & Windows Firewall

### 1. Register a Device
1. Sign in as **ADMIN** → **Management → IoT Devices** → **+ Register Device**.
2. Set the name, installed location, and default violation type.
3. Copy the **one-time API key** (`tfd_...`). Only its SHA-256 hash is stored.

### 2. Flash the Sketch
1. Copy `iot/esp32_cam_traffic/config.example.h` to `iot/esp32_cam_traffic/config.h` (gitignored).
2. Fill in `WIFI_SSID`, `WIFI_PASSWORD`, `SERVER_HOST` (the LAN IP printed by `run.bat`), `DEVICE_API_KEY`, and `VIOLATION_CODE`.
3. Open `iot/esp32_cam_traffic/esp32_cam_traffic.ino` in Arduino IDE:
   - Board: **AI Thinker ESP32-CAM**
   - Connect a push-button or active-LOW sensor between **GPIO 13** and **GND**.
   - Upload and open Serial Monitor at `115200` baud.

### 3. Allow Port 8080 in Windows Firewall (Required for LAN Uploads)
Run PowerShell **as Administrator** once so your ESP32-CAM can reach the Java server over Wi-Fi:

```powershell
New-NetFirewallRule -DisplayName "TrafficFine Server (TCP 8080)" -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8080 -Profile Private
```

*(Alternatively: Windows Defender Firewall → Advanced Settings → Inbound Rules → New Rule → Port → TCP `8080` → Allow the connection → Private network.)*

### 4. Demo Without Hardware
Use **Operations → Camera Simulator** (`ADMIN` or `OFFICER`) to capture a snapshot from your laptop webcam or upload any JPEG/PNG photo (max 5 MB).

---

## Pages (20 Total)

- **Public / Auth:** `/` (Landing), `/pages/login.html`, `/pages/register.html`, `/pages/change-password.html`, `/pages/profile.html`
- **Admin:** `/pages/admin-dashboard.html`, `/pages/admin-fines.html`, `/pages/admin-officers.html`, `/pages/admin-violations.html`, `/pages/admin-devices.html`, `/pages/admin-reports.html`
- **Officer:** `/pages/officer-dashboard.html`, `/pages/officer-issue-fine.html`, `/pages/officer-fines.html`
- **Shared Operations (Admin & Officer):** `/pages/capture-review.html`, `/pages/camera-simulator.html`
- **Owner:** `/pages/owner-dashboard.html`, `/pages/owner-vehicles.html`, `/pages/owner-payment.html`
- **Shared Receipt:** `/pages/receipt.html` (`@media print` print-ready layout)

---

## REST API Reference

All errors return `{"error": "message"}` with proper HTTP status codes (`200`, `201`, `400`, `401`, `403`, `404`, `409`, `429`, `500`).

### Health & Authentication
| Method | Route | Access | Purpose |
| --- | --- | --- | --- |
| `GET` | `/api/health` | Public | Server & MySQL status + table counts |
| `POST` | `/api/auth/register` | Public | Register `OWNER` account |
| `POST` | `/api/auth/login` | Public | Sign in (`HttpOnly; SameSite=Strict` cookie + Bearer token) |
| `POST` | `/api/auth/logout` | Auth | Revoke session |
| `GET` | `/api/auth/me` | Auth | Current authenticated user |
| `POST` | `/api/auth/change-password` | Auth | Update password & clear `must_change_password` |

### Officers & Violation Types
| Method | Route | Access | Purpose |
| --- | --- | --- | --- |
| `GET/POST` | `/api/users/officers` | `ADMIN` | List (search/filter/paginate) or create officer |
| `GET/PUT` | `/api/users/officers/{id}` | `ADMIN` | View or edit officer |
| `PATCH` | `/api/users/officers/{id}/status` | `ADMIN` | Activate / deactivate (revokes active sessions) |
| `GET` | `/api/violation-types` | Public / Auth | Active types publicly; `?active=all` for `ADMIN` |
| `GET` | `/api/violation-types/{id}` | Auth | Get violation type |
| `POST/PUT` | `/api/violation-types`, `/{id}` | `ADMIN` | Create or edit violation type (existing fines keep locked price) |
| `PATCH` | `/api/violation-types/{id}/status` | `ADMIN` | Activate / deactivate violation type |

### Vehicles, Fines, Payments & Reports
| Method | Route | Access | Purpose |
| --- | --- | --- | --- |
| `GET/POST` | `/api/vehicles` | Auth / `ADMIN`,`OFFICER` | List/search or register vehicle |
| `GET` | `/api/vehicles/lookup?vehicleNumber=...` | `ADMIN`, `OFFICER` | Lookup plate + fine history |
| `POST` | `/api/vehicles/link` | `OWNER` | Link vehicle only if account phone matches `owner_phone` |
| `GET` | `/api/vehicles/{id}`, `/{id}/fines` | `ADMIN`, `OFFICER`, Linked `OWNER` | Details & fine history |
| `GET/POST` | `/api/fines` | Auth / `OFFICER` | Role-scoped list or issue fine (price snapshot, +30d due date) |
| `GET` | `/api/fines/summary`, `/api/fines/{id}` | Auth | KPIs & details (includes `evidenceUrl` if from IoT) |
| `PATCH` | `/api/fines/{id}/cancel` | `ADMIN` | Cancel pending fine with required reason |
| `GET/POST` | `/api/payments` | `ADMIN`,`OWNER` / `OWNER` | Payment history or atomic simulated payment |
| `GET` | `/api/payments/by-fine/{fineId}`, `/{id}/receipt` | `ADMIN`, Issuing `OFFICER`, Linked `OWNER` | Printable receipt data |
| `GET` | `/api/reports/{summary,by-violation,officer-activity,repeat-offenders,export}` | `ADMIN` | Analytics & CSV downloads |

### IoT Devices, Captures & Notifications
| Method | Route | Access | Purpose |
| --- | --- | --- | --- |
| `GET/POST` | `/api/devices` | `ADMIN`,`OFFICER` / `ADMIN` | List devices or register (returns one-time API key) |
| `PUT` | `/api/devices/{id}` | `ADMIN` | Edit device |
| `PATCH` | `/api/devices/{id}/status` | `ADMIN` | Activate / deactivate device |
| `POST` | `/api/devices/{id}/rotate-key` | `ADMIN` | Rotate API key (returns new key once) |
| `POST` | `/api/iot/captures` | `X-Device-Key` | Raw JPEG/PNG or base64 JSON upload (magic-byte check, 5 MB limit, 10/min rate limit, duplicate SHA-256 reject) |
| `POST` | `/api/iot/simulator-upload` | `ADMIN`, `OFFICER` | Camera Simulator upload |
| `GET` | `/api/iot/captures`, `/{id}` | `ADMIN`, `OFFICER` | Capture review queue & details |
| `GET` | `/api/iot/captures/{id}/image` | `ADMIN`, `OFFICER`, Linked `OWNER` | Protected evidence photo streaming (`nosniff`) |
| `POST` | `/api/iot/captures/{id}/ocr` | `ADMIN`, `OFFICER` | Re-run Tesseract OCR |
| `POST` | `/api/iot/captures/{id}/approve` | `ADMIN`, `OFFICER` | Confirm plate & violation → create fine + notify owner atomically |
| `POST` | `/api/iot/captures/{id}/reject` | `ADMIN`, `OFFICER` | Reject capture with reason (no fine created) |
| `GET` | `/api/notifications` | Auth | Current user's notifications & unread count |
| `PATCH` | `/api/notifications/{id}/read`, `/read-all` | Auth | Mark one or all notifications read |

---

## Security & Honest IoT Design

- **No fake AI claims:** Neither the ESP32-CAM nor the Camera Simulator claims to detect traffic violations using AI. The violation type comes strictly from the device configuration or trigger setting, and **no fine is ever created until a human officer approves the capture**.
- **Simulated Payments Only:** No real card numbers, CVVs, PINs, or bank credentials are ever collected.
- **Security Hardening:** PBKDF2-HMAC-SHA256 passwords (120k iterations, unique salt), SHA-256 hashed one-time device API keys, 256-bit `SecureRandom` session tokens (`HttpOnly; SameSite=Strict`), server-side RBAC & ownership checks on every route and evidence image, `PreparedStatement` for every query, path traversal defense, JPEG/PNG magic-byte verification, rate limiting, duplicate SHA-256 rejection, safe DOM rendering, and CSV formula-injection neutralization.

---

## Troubleshooting

- **ESP32-CAM upload times out / connection refused:** Confirm the PC and ESP32 are on the same 2.4 GHz Wi-Fi network, verify `SERVER_HOST` matches the LAN IP printed by `run.bat`, and add the Windows Firewall inbound rule for TCP port `8080`.
- **OCR shows `UNAVAILABLE`:** Verify `ocr.tesseract.path` and `ocr.tessdata.path` in `config/db.properties` point to valid files/folders. Manual plate entry always works as a fallback.
- **OCR misses a plate on a noisy photo:** Use **Re-run OCR** or enter the plate manually after visually inspecting the evidence photo.
- **Port `8080` already in use:** Close the existing **"TrafficFine Server"** console window before re-running `run.bat`.
- **Reset DB credentials:** Delete `config/db.properties` and run `run.bat` again (this does not delete database data).

---

## Deploy Online (Render Free + TiDB Cloud Serverless)

The repository is cloud-ready with a multi-stage `Dockerfile` (Java 17 + `mysql-connector-j-8.4.0.jar` + `tesseract-ocr` + `ca-certificates`) and `render.yaml`.

### 1. Provision a TiDB Cloud Serverless Database
1. Create a free **TiDB Cloud Serverless** cluster at [tidbcloud.com](https://tidbcloud.com).
2. Click **Connect** → choose **Standard Connection** and note:
   - `DB_HOST` (e.g., `gateway01.ap-southeast-1.prod.aws.tidbcloud.com`)
   - `DB_PORT` (`4000`)
   - `DB_USER` (e.g., `<prefix>.root`)
   - `DB_PASSWORD` (your generated password)
   - `DB_NAME` (e.g., `traffic_fine_db` or `test`)
   - `DB_SSL=true` (uses `sslMode=VERIFY_IDENTITY` against system CA certs)

### 2. Deploy on Render (Free Web Service)
1. Sign in to [Render](https://render.com) → **New +** → **Web Service** (or **Blueprint** using `render.yaml`).
2. Connect the GitHub repo `hari-haran-102004/smart-traffic-fine-management` and choose **Docker** runtime with health check `/api/health`.
3. Set these **Environment Variables**:
   - `PORT=8080`
   - `DB_HOST=<your-tidb-host>`
   - `DB_PORT=4000`
   - `DB_NAME=traffic_fine_db`
   - `DB_USER=<your-tidb-user>`
   - `DB_PASSWORD=<your-tidb-password>`
   - `DB_SSL=true`
   - `ADMIN_EMAIL=<your-admin-email>`
   - `ADMIN_PASSWORD=<strong-password-min-8-chars-with-letter-and-number>`
4. Click **Deploy Web Service**.
   - **Security:** In online mode, **no demo passwords** (`Admin@123`, `Officer@123`, `Owner@123`) are ever created. Only the 8 violation types and your `ADMIN_EMAIL` / `ADMIN_PASSWORD` admin account are seeded.
   - **Ephemeral disk note:** Render's free tier clears local `uploads/evidence/` files on container restart; the app handles missing photos gracefully without crashing.

