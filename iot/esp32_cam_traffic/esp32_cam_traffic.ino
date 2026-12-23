/*
 * Vehicle Traffic Fine Management System — ESP32-CAM Capture Client
 * Board: AI-Thinker ESP32-CAM (2.4 GHz Wi-Fi)
 *
 * How it works:
 *   - Connects to Wi-Fi using values from config.h (copy from config.example.h).
 *   - Waits for a trigger (push-button or active-LOW IR/ultrasonic sensor on TRIGGER_PIN).
 *   - Captures a JPEG photo and uploads raw binary bytes to POST /api/iot/captures
 *     with headers: Content-Type: image/jpeg, X-Device-Key, X-Violation-Code.
 *
 * Note:
 *   The ESP32-CAM does NOT detect traffic violations using AI. The violation type
 *   comes from VIOLATION_CODE configured for this device / trigger.
 *   All captures enter a PENDING queue for Officer Review before any fine is issued.
 */

#include "esp_camera.h"
#include <WiFi.h>
#include <HTTPClient.h>
#include "config.h"

// AI-Thinker ESP32-CAM pin definitions
#define PWDN_GPIO_NUM     32
#define RESET_GPIO_NUM    -1
#define XCLK_GPIO_NUM      0
#define SIOD_GPIO_NUM     26
#define SIOC_GPIO_NUM     27
#define Y9_GPIO_NUM       35
#define Y8_GPIO_NUM       34
#define Y7_GPIO_NUM       39
#define Y6_GPIO_NUM       36
#define Y5_GPIO_NUM       21
#define Y4_GPIO_NUM       19
#define Y3_GPIO_NUM       18
#define Y2_GPIO_NUM        5
#define VSYNC_GPIO_NUM    25
#define HREF_GPIO_NUM     23
#define PCLK_GPIO_NUM     22

const unsigned long DEBOUNCE_MS = 3000;
unsigned long lastTriggerMs = 0;

bool initCamera() {
  camera_config_t config;
  config.ledc_channel = LEDC_CHANNEL_0;
  config.ledc_timer = LEDC_TIMER_0;
  config.pin_d0 = Y2_GPIO_NUM;
  config.pin_d1 = Y3_GPIO_NUM;
  config.pin_d2 = Y4_GPIO_NUM;
  config.pin_d3 = Y5_GPIO_NUM;
  config.pin_d4 = Y6_GPIO_NUM;
  config.pin_d5 = Y7_GPIO_NUM;
  config.pin_d6 = Y8_GPIO_NUM;
  config.pin_d7 = Y9_GPIO_NUM;
  config.pin_xclk = XCLK_GPIO_NUM;
  config.pin_pclk = PCLK_GPIO_NUM;
  config.pin_vsync = VSYNC_GPIO_NUM;
  config.pin_href = HREF_GPIO_NUM;
  config.pin_sscb_sda = SIOD_GPIO_NUM;
  config.pin_sscb_scl = SIOC_GPIO_NUM;
  config.pin_pwdn = PWDN_GPIO_NUM;
  config.pin_reset = RESET_GPIO_NUM;
  config.xclk_freq_hz = 20000000;
  config.pixel_format = PIXFORMAT_JPEG;

  if (psramFound()) {
    config.frame_size = FRAMESIZE_SVGA;  // 800x600: clear for OCR, fast upload
    config.jpeg_quality = 10;
    config.fb_count = 2;
  } else {
    config.frame_size = FRAMESIZE_VGA;   // 640x480
    config.jpeg_quality = 12;
    config.fb_count = 1;
  }

  esp_err_t err = esp_camera_init(&config);
  if (err != ESP_OK) {
    Serial.printf("Camera init failed with error 0x%x\n", err);
    return false;
  }
  return true;
}

void connectWiFi() {
  if (WiFi.status() == WL_CONNECTED) return;
  Serial.printf("Connecting to Wi-Fi '%s'...\n", WIFI_SSID);
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);

  int attempts = 0;
  while (WiFi.status() != WL_CONNECTED && attempts < 30) {
    delay(500);
    Serial.print(".");
    attempts++;
  }
  Serial.println();

  if (WiFi.status() == WL_CONNECTED) {
    Serial.print("Wi-Fi connected! ESP32 IP: ");
    Serial.println(WiFi.localIP());
  } else {
    Serial.println("Wi-Fi connection failed. Will retry on next trigger.");
  }
}

void captureAndUpload() {
  connectWiFi();
  if (WiFi.status() != WL_CONNECTED) {
    Serial.println("Aborting upload: no Wi-Fi connection.");
    return;
  }

  if (USE_FLASH_LED) {
    digitalWrite(FLASH_LED_PIN, HIGH);
    delay(80);
  }

  camera_fb_t *fb = esp_camera_fb_get();

  if (USE_FLASH_LED) {
    digitalWrite(FLASH_LED_PIN, LOW);
  }

  if (!fb) {
    Serial.println("Camera capture failed.");
    return;
  }

  Serial.printf("Captured JPEG: %u bytes. Uploading...\n", (unsigned int)fb->len);

  String url = String("http://") + SERVER_HOST + ":" + String(SERVER_PORT) + UPLOAD_PATH;
  HTTPClient http;
  http.setTimeout(15000);
  http.begin(url);
  http.addHeader("Content-Type", "image/jpeg");
  http.addHeader("X-Device-Key", DEVICE_API_KEY);
  http.addHeader("X-Violation-Code", VIOLATION_CODE);

  int httpCode = http.POST(fb->buf, fb->len);
  String response = http.getString();
  http.end();
  esp_camera_fb_return(fb);

  if (httpCode > 0) {
    Serial.printf("HTTP %d: %s\n", httpCode, response.c_str());
  } else {
    Serial.printf("Upload failed: %s\n", http.errorToString(httpCode).c_str());
  }
}

void setup() {
  Serial.begin(115200);
  Serial.println("\nTrafficFine ESP32-CAM Client starting...");

  pinMode(TRIGGER_PIN, INPUT_PULLUP);
  if (USE_FLASH_LED) {
    pinMode(FLASH_LED_PIN, OUTPUT);
    digitalWrite(FLASH_LED_PIN, LOW);
  }

  if (!initCamera()) {
    Serial.println("Restarting in 5 seconds...");
    delay(5000);
    ESP.restart();
  }

  connectWiFi();
  Serial.printf("Ready! Trigger capture by pulling GPIO %d LOW (button/sensor).\n", TRIGGER_PIN);
}

void loop() {
  if (digitalRead(TRIGGER_PIN) == LOW) {
    unsigned long now = millis();
    if (now - lastTriggerMs >= DEBOUNCE_MS) {
      lastTriggerMs = now;
      captureAndUpload();
    }
  }
  delay(25);
}
