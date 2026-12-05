#include <Arduino.h>
#include <SPI.h>
#include <NimBLEDevice.h>
#include <RadioLib.h>

// Pocket Flipper ESP32-S3 + CC1101 bridge.
// This firmware is receive-only: no remote replay, cloning, or RF transmission.

static const char* DEVICE_NAME = "PocketFlipper-S3";
static const char* SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E";
static const char* RX_UUID      = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E";
static const char* TX_UUID      = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E";

// Default ESP32-S3 DevKit wiring. Change these defines to match your board.
#ifndef PF_CC1101_CS
#define PF_CC1101_CS   10
#define PF_CC1101_GDO0  9
#define PF_CC1101_SCK  12
#define PF_CC1101_MISO 13
#define PF_CC1101_MOSI 11
#endif

// Receive-only scan presets. Adjust for the user's country and local regulations.
static const float SCAN_FREQUENCIES_MHZ[] = {433.05f, 433.92f, 434.42f};
static constexpr size_t SCAN_CHANNEL_COUNT =
    sizeof(SCAN_FREQUENCIES_MHZ) / sizeof(SCAN_FREQUENCIES_MHZ[0]);

static Module cc1101Module(PF_CC1101_CS, PF_CC1101_GDO0, RADIOLIB_NC, RADIOLIB_NC);
static CC1101 radio(&cc1101Module);
static bool radioReady = false;
static volatile bool scanRequested = false;
static volatile bool scanCancelled = false;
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

static String radioStatus() {
  if (!radioReady) return "SUBGHZ_STATUS;cc1101=NOT_FOUND;mode=RX_ONLY";
  return String("SUBGHZ_STATUS;cc1101=READY;mode=RX_ONLY;frequency_mhz=433.92;rssi_dbm=") +
         String(radio.getRSSI(), 1);
}

static String runCommand(String command) {
  command.trim();
  String upper = command;
  upper.toUpperCase();

  if (upper == "PING") return "PONG";
  if (upper == "INFO") {
    return String("INFO;board=ESP32-S3;chip=") + ESP.getChipModel() +
        ";revision=" + ESP.getChipRevision() +
        ";free_heap=" + ESP.getFreeHeap() +
        ";cc1101=" + (radioReady ? "READY" : "NOT_FOUND");
  }
  if (upper == "HELP") {
    return "Commands: PING, INFO, HELP, SUBGHZ_STATUS, SUBGHZ_SCAN, SUBGHZ_STOP";
  }
  if (upper == "SUBGHZ_STATUS") return radioStatus();

  if (upper == "SUBGHZ_SCAN") {
    if (!radioReady) return "ERR;CC1101_NOT_READY;check_wiring_and_power";
    scanCancelled = false;
    scanRequested = true;
    return "OK;SUBGHZ_SCAN_STARTED;mode=PASSIVE_RX_ONLY";
  }
  if (upper == "SUBGHZ_STOP") {
    scanCancelled = true;
    scanRequested = false;
    return "OK;SUBGHZ_SCAN_STOPPED";
  }
  return "ERR;unsupported_command;send=HELP";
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
      else { bleLine = ""; sendReply("ERR;command_too_long"); break; }
    }
  }
};

static void runPassiveScan() {
  scanRequested = false;
  sendReply("SCAN_BEGIN;channels=" + String(SCAN_CHANNEL_COUNT) + ";mode=PASSIVE_RX_ONLY");

  for (size_t i = 0; i < SCAN_CHANNEL_COUNT; ++i) {
    if (scanCancelled) break;
    const float frequency = SCAN_FREQUENCIES_MHZ[i];
    radio.standby();
    int state = radio.setFrequency(frequency);
    if (state != RADIOLIB_ERR_NONE) {
      sendReply("SCAN_RESULT;frequency_mhz=" + String(frequency, 2) +
                ";status=SET_FREQUENCY_FAILED;code=" + String(state));
      continue;
    }

    // Direct receive mode exposes live RSSI rather than only the last packet RSSI.
    state = radio.receiveDirect();
    if (state != RADIOLIB_ERR_NONE) {
      sendReply("SCAN_RESULT;frequency_mhz=" + String(frequency, 2) +
                ";status=RX_START_FAILED;code=" + String(state));
      continue;
    }

    delay(120);
    const float rssi = radio.getRSSI();
    const bool activity = rssi > -85.0f;
    sendReply("SCAN_RESULT;frequency_mhz=" + String(frequency, 2) +
              ";rssi_dbm=" + String(rssi, 1) +
              ";activity=" + (activity ? "POSSIBLE" : "LOW") +
              ";decoded=false");
    radio.standby();
  }

  radio.startReceive();
  sendReply(scanCancelled ? "SCAN_END;status=CANCELLED" : "SCAN_END;status=COMPLETE");
  scanCancelled = false;
}

void setup() {
  Serial.begin(115200);
  delay(250);
  Serial.println("\nPocket Flipper ESP32-S3 + CC1101 firmware");
  Serial.println("USB commands: PING, INFO, HELP, SUBGHZ_STATUS, SUBGHZ_SCAN, SUBGHZ_STOP");

  SPI.begin(PF_CC1101_SCK, PF_CC1101_MISO, PF_CC1101_MOSI, PF_CC1101_CS);
  const int radioState = radio.begin(433.92);
  radioReady = (radioState == RADIOLIB_ERR_NONE);
  if (radioReady) {
    radio.startReceive();
    Serial.println("CC1101 initialized in passive receive mode.");
  } else {
    Serial.printf("CC1101 initialization failed: %d\n", radioState);
  }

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
  Serial.println("BLE UART advertising started: PocketFlipper-S3");
}

void loop() {
  while (Serial.available()) {
    const char c = static_cast<char>(Serial.read());
    if (c == '\n' || c == '\r') handleLine(usbLine);
    else if (usbLine.length() < 160) usbLine += c;
    else { usbLine = ""; Serial.println("ERR;command_too_long"); }
  }

  if (scanRequested && radioReady) runPassiveScan();
  delay(2);
}
