# 4. Operating-system compatibility matrix

**No working RMW2501 port of any alternative OS was found.**

| Platform | What it is | CPU fit | Display / GPU | Bluetooth | Sensors / GPS | Difficulty | RMW2501 port |
|---|---|---|---|---|---|---|---|
| **Actions SDK (Zephyr 2.7 fork)** | Full RTOS + SDK | **Native**, has ATS3085S4 boards | Leopard LCD driver, several AMOLED panels, VGLite GPU | Vendor stack as binary `libbt_stack.a` | HR, motion and GNSS drivers exist; Watch 5 parts unknown | High | None |
| **Upstream Zephyr** | Full RTOS | Architecture yes; **no Actions SoC** | To be written | To be written (controller undocumented) | Partial | Very high | None |
| **FreeRTOS** | Kernel only | Yes | All to be written | All to be written | All to be written | Very high | None |
| **InfiniTime** | Firmware on FreeRTOS | Written for nRF52832 | ST7789 SPI, small LCD | NimBLE on Nordic radio | No GPS | Very high (UI code reusable) | None |
| **wasp-os** | MicroPython firmware | nRF52 only | PineTime-class LCD | Nordic | No GPS | Very high | None |
| **Glyphix** | **App framework**, not an OS | Cortex-M33 binaries in SDK | Uses host OS | Uses host OS | Through host APIs | High; vendor binaries | None |
| **MicroEJ VEE Wear** | **App platform**, not an OS | Announced for ATS3085S/E | Uses host | Uses host | Uses host | Not practical alone; commercial | None |

Sources: [Actions SDK](https://github.com/lvgl/lv_port_actions_technology) · [Zephyr SoC tree](https://github.com/zephyrproject-rtos/zephyr/tree/main/soc) (no Actions directory) · [InfiniTime](https://github.com/InfiniTimeOrg/InfiniTime) · [PineTime hardware](https://pine64.org/documentation/PineTime/Hardware/) · [wasp-os](https://docs.wasp-os.org/README.html) · [MicroEJ and Actions](https://www.microej.com/press_release/microej-and-actions-technology-bring-premium-features-to-affordable-smartwatches/). Difficulty ratings, and "commercial" for MicroEJ, are my assessment.

## Memory requirements

- **Actions SDK:** its S4 board config uses 911 KB SRAM and 4 MB PSRAM.
- **InfiniTime / wasp-os:** they run on nRF52-class parts with far less memory than this watch, so memory is not the obstacle. Drivers and the radio are.
- **Glyphix / VEE Wear:** no minimum was found in the pages read. One ATS3085S researcher measured a 768 KB JavaScript heap ([notes](https://github.com/mscat-app/muse-charm-research)).

## The realistic candidate

If the OS is ever replaced, use the **Actions SDK**, not InfiniTime or wasp-os. It already boots this chip family. Remaining blockers, in order:

1. A way to write the chip and recover it.
2. The Watch 5's pin map, panel, touch and sensor parts.
3. Licensing. The repository has no top-level licence and includes closed libraries for Bluetooth, display and boot. A result built on it would be **custom, but not fully open source**.

Losing the vendor image would also lose its health algorithms, NFC functions and calibration unless each were rebuilt.
