#include <Arduino.h>
#include <NimBLEDevice.h>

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

static String runCommand(String command) {
  command.trim();
  command.toUpperCase();
  if (command == "PING") return "PONG";
  if (command == "INFO") return String("PocketFlipper ESP32; chip=") + ESP.getChipModel() +
      "; revision=" + ESP.getChipRevision() + "; free_heap=" + ESP.getFreeHeap();
  if (command == "HELP") return "Commands: PING, INFO, HELP";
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
  delay(2);
}
