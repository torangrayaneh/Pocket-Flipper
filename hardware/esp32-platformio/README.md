# Pocket Flipper ESP32-S3 + CC1101

Firmware target selected for Pocket Flipper: **ESP32-S3 + CC1101**.

## Current implementation

- BLE UART (Nordic UART Service) and USB CDC serial command transport.
- CC1101 initialization and passive RSSI scan on a small, configurable set of receive frequencies.
- Commands: `PING`, `INFO`, `HELP`, `SUBGHZ_STATUS`, `SUBGHZ_SCAN`, `SUBGHZ_STOP`.
- Scan results report frequency, RSSI and a coarse activity indicator. RSSI activity is not a decoded remote protocol or proof that a remote is compatible.

This firmware is deliberately receive-only. It does not transmit, clone, replay, or bypass rolling-code/access-control systems. Future protocol decoding must be limited to documented, authorized devices and must not defeat rolling-code protections.

## Default ESP32-S3 wiring

| CC1101 | ESP32-S3 GPIO |
|---|---:|
| VCC | 3V3 only |
| GND | GND |
| SCK | 12 |
| SI / MOSI | 11 |
| SO / MISO | 13 |
| CSN | 10 |
| GDO0 | 9 |
| GDO2 | Not connected |

Pin mapping is defined by `PF_CC1101_*` macros in `src/main.cpp`. Verify the exact ESP32-S3 board pinout before wiring. Do not connect CC1101 VCC to 5V; use a 3.3V-compatible module and a suitable antenna.

## Build and flash

Install PlatformIO, then:

```sh
pio run -e esp32-s3-devkitc-1
pio run -e esp32-s3-devkitc-1 -t upload
pio device monitor -b 115200
```

Connect Android over BLE using device name `PocketFlipper-S3`, or connect USB-C/OTG and grant USB permission.

## BLE UART profile

| Role | UUID | Properties |
|---|---|---|
| Service | 6E400001-B5A3-F393-E0A9-E50E24DCCA9E | — |
| RX (phone to board) | 6E400002-B5A3-F393-E0A9-E50E24DCCA9E | Write / Write Without Response |
| TX (board to phone) | 6E400003-B5A3-F393-E0A9-E50E24DCCA9E | Notify |

Commands are UTF-8 lines terminated by newline. Scan replies use semicolon-separated key/value fields:
- `SCAN_BEGIN;channels=3;mode=PASSIVE_RX_ONLY`
- `SCAN_RESULT;frequency_mhz=433.92;rssi_dbm=-72.0;activity=POSSIBLE;decoded=false`
- `SCAN_END;status=COMPLETE`

## Regional compliance

The default frequency list is only a development preset, not a declaration that these frequencies or antenna/power settings are legal everywhere. Configure the receive list for the operating country and applicable rules. No RF transmission is implemented.
