#include <Arduino.h>
#include <NimBLEDevice.h>
#include <SPI.h>
#include <RadioLib.h>

#ifndef PF_CC1101_SCK
#define PF_CC1101_SCK 18
#endif
#ifndef PF_CC1101_MISO
#define PF_CC1101_MISO 19
#endif
#ifndef PF_CC1101_MOSI
#define PF_CC1101_MOSI 23
#endif
#ifndef PF_CC1101_CS
#define PF_CC1101_CS 5
#endif
#ifndef PF_CC1101_GDO0
#define PF_CC1101_GDO0 4
#endif
#ifndef PF_CC1101_GDO2
#define PF_CC1101_GDO2 2
#endif

// Receive-only activity detector: never decodes or stores remote payloads.
static CC1101 rf = new Module(PF_CC1101_CS, PF_CC1101_GDO0, RADIOLIB_NC, PF_CC1101_GDO2);
static bool rfReady = false;
static bool rfListening = false;
static float rfFrequencyMHz = 433.92f;
static unsigned long lastRfReportMs = 0;
static const float RF_ACTIVITY_THRESHOLD_DBM = -82.0f;

// Pocket Flipper's documented BLE UART profile (Nordic UART Service).
static const char* DEVICE_NAME = "PocketFlipper-ESP32";
static const char* SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E";
static const char* RX_UUID      = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"; // phone -> ESP32
static const char* TX_UUID      = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"; // ESP32 -> phone

static NimBLECharacteristic* txCharacteristic = nullptr;
static String usbLine;
static String bleLine;

static void sendReply(const String& message) {
  Serial.println(message);
  if (txCharacteristic != nullptr) {
    txCharacteristic->setValue(message.c_str());
    txCharacteristic->notify();
  }
}

static int initializeRadio(float frequencyMHz) {
  if (frequencyMHz < 300.0f || frequencyMHz > 928.0f) return -999;
  if (!rfReady) {
    SPI.begin(PF_CC1101_SCK, PF_CC1101_MISO, PF_CC1101_MOSI, PF_CC1101_CS);
    const int state = rf.begin(frequencyMHz);
    if (state != RADIOLIB_ERR_NONE) return state;
    rfReady = true;
  } else {
    rf.standby();
    const int state = rf.setFrequency(frequencyMHz);
    if (state != RADIOLIB_ERR_NONE) return state;
  }
  rfFrequencyMHz = frequencyMHz;
  return RADIOLIB_ERR_NONE;
}

static String runCommand(String command) {
  command.trim();
  command.toUpperCase();
  if (command == "PING") return "PONG";
  if (command == "RF_CHECK") {
    const int state = initializeRadio(433.92f);
    if (state != RADIOLIB_ERR_NONE) return String("ERR: CC1101 init failed; code=") + state;
    rf.standby();
    rfListening = false;
    return String("CC1101_OK;FREQ_MHZ=") + String(rfFrequencyMHz, 2) + ";MODE=receive-only";
  }
  if (command == "RF_STATUS") return String("RF_READY=") + (rfReady ? "1" : "0") + ";RF_LISTENING=" + (rfListening ? "1" : "0") + ";FREQ_MHZ=" + String(rfFrequencyMHz, 2);
  if (command.startsWith("RF_ARM ")) {
    const float requested = command.substring(7).toFloat();
    const int state = initializeRadio(requested);
    if (state != RADIOLIB_ERR_NONE) return String("ERR: CC1101 init/frequency failed; code=") + state;
    const int rxState = rf.startReceive();
    if (rxState != RADIOLIB_ERR_NONE) return String("ERR: receiver start failed; code=") + rxState;
    rfListening = true;
    lastRfReportMs = 0;
    return String("RF_LISTENING;FREQ_MHZ=") + String(rfFrequencyMHz, 2) + ";MODE=carrier-activity-only;PAYLOAD_CAPTURE=disabled";
  }
  if (command == "RF_STOP") {
    if (rfReady) rf.standby();
    rfListening = false;
    return "RF_STOPPED";
  }
  if (command == "INFO") return String("PocketFlipper ESP32; chip=") + ESP.getChipModel() +
      "; revision=" + ESP.getChipRevision() + "; free_heap=" + ESP.getFreeHeap();
  if (command == "HELP") return "Commands: PING, INFO, HELP, RF_CHECK, RF_STATUS, RF_ARM <MHz>, RF_STOP";
  return "ERR: unsupported command; send HELP";
}

static void handleLine(String& buffer) {
  if (buffer.length() == 0) return;
  const String command = buffer;
  buffer = "";
  sendReply(runCommand(command));
}

class RxCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& info) override {
    (void)info;
    const std::string value = characteristic->getValue();
    for (char c : value) {
      if (c == '\n' || c == '\r') handleLine(bleLine);
      else if (bleLine.length() < 160) bleLine += c;
      else { bleLine = ""; sendReply("ERR: command too long"); break; }
    }
  }
};

void setup() {
  Serial.begin(115200);
  delay(250);
  Serial.println("\nPocket Flipper ESP32 diagnostic firmware");
  Serial.println("USB commands: PING, INFO, HELP");

  NimBLEDevice::init(DEVICE_NAME);
  NimBLEServer* server = NimBLEDevice::createServer();
  NimBLEService* service = server->createService(SERVICE_UUID);

  txCharacteristic = service->createCharacteristic(
      TX_UUID, NIMBLE_PROPERTY::NOTIFY);
  NimBLECharacteristic* rx = service->createCharacteristic(
      RX_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR);
  rx->setCallbacks(new RxCallbacks());

  service->start();
  NimBLEAdvertising* advertising = NimBLEDevice::getAdvertising();
  advertising->addServiceUUID(SERVICE_UUID);
  advertising->start();
  Serial.println("BLE UART advertising started: PocketFlipper-ESP32");
}

void loop() {
  while (Serial.available()) {
    const char c = static_cast<char>(Serial.read());
    if (c == '\n' || c == '\r') handleLine(usbLine);
    else if (usbLine.length() < 160) usbLine += c;
    else { usbLine = ""; Serial.println("ERR: command too long"); }
  }
  if (rfListening && millis() - lastRfReportMs >= 700) {
    lastRfReportMs = millis();
    const float rssi = rf.getRSSI();
    if (rssi > RF_ACTIVITY_THRESHOLD_DBM) {
      sendReply(String("RF_ACTIVITY;RSSI_DBM=") + String(rssi, 1) +
                ";FREQ_MHZ=" + String(rfFrequencyMHz, 2) +
                ";PAYLOAD_CAPTURE=disabled");
    }
  }
  delay(2);
}
