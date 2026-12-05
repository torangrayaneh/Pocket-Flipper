# Pocket Flipper ESP32 bridge

This firmware gives Pocket Flipper a known-good, deliberately small diagnostic target over BLE UART and USB serial. It does **not** emulate Flipper Zero or expose radio/access-control operations.

## Supported boards

- ESP32 DevKit V1: BLE plus USB serial through the board's USB-to-UART bridge.
- ESP32-S3 DevKit: BLE plus native USB CDC (select the `esp32-s3-devkitc-1` PlatformIO environment).

Use a data-capable USB-OTG cable and grant Android's USB permission when prompted. On classic ESP32 boards, the USB connector normally reaches a USB-to-UART bridge; it is not native USB.

## Build and flash

Install PlatformIO, then from this directory run:

```sh
pio run -e esp32dev
pio run -e esp32dev -t upload
pio device monitor -b 115200
```

For ESP32-S3 use `-e esp32-s3-devkitc-1`. Board-specific boot/USB settings may be required by the particular S3 devkit.

## BLE UART profile

The device advertises as `PocketFlipper-ESP32` and exposes the Nordic UART Service:

| Role | UUID | Properties |
|---|---|---|
| Service | 6E400001-B5A3-F393-E0A9-E50E24DCCA9E | — |
| RX (phone to board) | 6E400002-B5A3-F393-E0A9-E50E24DCCA9E | Write / Write Without Response |
| TX (board to phone) | 6E400003-B5A3-F393-E0A9-E50E24DCCA9E | Notify |

Send UTF-8 commands terminated by newline:

- `PING` → `PONG`
- `INFO` → chip, revision and free heap
- `HELP` → supported command list

The same commands work in the USB serial monitor at 115200 baud. This protocol is intentionally limited to connectivity and board diagnostics. Future hardware functions must be added as explicit, documented commands with input validation and safe electrical limits.

## Wiring and safety

- Never connect ESP32 GPIO directly to a phone connector.
- Use USB-OTG or a properly level-shifted/protected interface.
- Confirm the devkit's logic voltage and pinout before connecting external circuits.
- Do not connect 5 V to ESP32 GPIO.


## CC1101 carrier-activity monitor (receive-only)

The firmware provides a basic **carrier-activity-only** monitor for authorized bench testing. It reports frequency and RSSI (signal strength), but deliberately does not decode, save, clone, or replay remote-control payloads or rolling-code material.

### Default classic ESP32 DevKit wiring

| CC1101 | ESP32 DevKit |
|---|---:|
| SCK | GPIO 18 |
| MISO | GPIO 19 |
| MOSI | GPIO 23 |
| CSN | GPIO 5 |
| GDO0 | GPIO 4 |
| GDO2 | GPIO 2 |
| VCC | 3.3 V only |
| GND | GND |

Pinouts differ across boards. Change the `PF_CC1101_*` build definitions for your exact board before wiring. Never apply 5 V to CC1101 or ESP32 GPIO. ESP32-S3 boards require a pin map confirmed against the exact devkit; do not assume classic ESP32 pins.

### Commands

- `RF_STATUS` — report module and listening status.
- `RF_ARM 433.92` — listen for carrier activity on the selected frequency.
- `RF_STOP` — stop listening.
- `RF_ACTIVITY` notifications include only frequency and RSSI; payload capture is disabled.

This is **not** a universal one-press remote copier. A detected carrier does not identify a valid protocol or make a replacement transmitter. For rolling-code vehicles, gates, and access systems, enroll a manufacturer-approved transmitter using the official receiver/vehicle procedure. Frequency use and transmit permissions vary by country; this firmware feature is receive-only.

### ESP32-S3 DevKitC-1 pin map used by this build

For the PlatformIO `esp32-s3-devkitc-1` environment the configured pins are SCK=12, MISO=13, MOSI=11, CS=10, GDO0=9, GDO2=8. Confirm these pins are free on the exact board revision before wiring. If your board differs, edit the `PF_CC1101_*` definitions in that environment and rebuild.
