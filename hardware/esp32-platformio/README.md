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
