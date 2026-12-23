#pragma once
// Copy this file to config.h (gitignored) and fill in your Wi-Fi & device values.

// Wi-Fi credentials (ESP32 supports 2.4 GHz only)
#define WIFI_SSID       "YOUR_WIFI_NAME"
#define WIFI_PASSWORD   "YOUR_WIFI_PASSWORD"

// Java server LAN IP printed by run.bat at startup (e.g. "172.16.196.62")
#define SERVER_HOST     "172.16.196.62"
#define SERVER_PORT     8080
#define UPLOAD_PATH     "/api/iot/captures"

// One-time API key generated in Admin -> Management -> IoT Devices
#define DEVICE_API_KEY  "tfd_REPLACE_WITH_YOUR_DEVICE_API_KEY"

// Configured violation code for this camera/trigger (camera does NOT detect violations via AI)
#define VIOLATION_CODE  "RED_LIGHT"

// Trigger pin: connect push button or active-LOW sensor output between GPIO 13 and GND
#define TRIGGER_PIN     13
// Optional status/flash LED (AI-Thinker onboard white LED is GPIO 4; keep brief!)
#define FLASH_LED_PIN   4
#define USE_FLASH_LED   0
