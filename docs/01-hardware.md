# 1. Hardware specification report

Evidence grades: **[A]** primary (regulator, chip vendor, source code) · **[B]** hands-on review · **[C]** spec aggregator · **[I]** inference. Status labels are defined in the [README](../README.md).

## 1.1 What is established

| Item | Value | Grade | Source |
|---|---|---|---|
| Model / FCC ID | RMW2501 / 2AUYFRMW2501, granted 2025-07-22 | A | [FCC record mirror](https://fccid.io/2AUYFRMW2501) |
| Radios | BLE and Bluetooth Classic, 2402–2480 MHz; 13.56 MHz NFC | A | [FCC record mirror](https://fccid.io/2AUYFRMW2501) |
| Internal device code | `GTX10` | A | `deviceId` in stock faces, which I parsed directly ([faces](https://github.com/zemtcovsk/RealmeFaces/tree/HEAD/app/src/main/assets/faces)); also [iwf-tools](https://github.com/HighwayStar/iwf-tools) |
| Display | 1.97" AMOLED, 390×450. Stock face backgrounds are also 390×450 | A/B | Parsed faces; [iXBT](https://www.ixbt.com/mobile/realme-watch-5-review.html) |
| Battery | 460 mAh, ZWD532626V | C | [The Tech Outlook, citing FCC](https://www.thetechoutlook.com/tech-whispers/realme-watch-5-spotted-on-the-eec-and-fcc-certification-websites/) |
| Charging | Magnetic, **two contacts** | B | [iXBT](https://www.ixbt.com/mobile/realme-watch-5-review.html) |
| User storage | 30 MB for music | B | iXBT; [FoneArena](https://www.fonearena.com/blog/470586/realme-watch-5-review.html); [Gadgetbyte](https://www.gadgetbytenepal.com/realme-watch-5-review/) |
| GNSS | On-board: GPS, Galileo, GLONASS, BDS, QZSS; described as single-band | B | iXBT; Gadgetbyte |
| Sensors | Accelerometer, optical HR/SpO2, compass; microphone and speaker | B/C | FoneArena; [G&W](https://gadgetsandwearables.com/technical-specs/realme-watch-5/) |

## 1.2 Chipset: ATS3085S4 is LIKELY, not confirmed

| Source | Says |
|---|---|
| [GSMchoice](https://www.gsmchoice.com/en/catalogue/realme/watch-5/) (search extract only) | ATS3085S4 |
| [Gadgetbyte](https://www.gadgetbytenepal.com/product/realme-watch-5/) | ATS3085S4, 8 MB PSRAM, 128 MB storage |
| [Gadgets & Wearables](https://gadgetsandwearables.com/technical-specs/realme-watch-5/) | ATS3085S, 8 MB RAM, 4 GB storage |

All three are aggregators. **No chip marking was seen.** The Actions family is supported independently by an XDA thread title grouping "IDO/VeryFit Smartwatches using the Actions MCUs" ([thread](https://xdaforums.com/t/watchfaces-for-ido-veryfit-smartwatches-using-the-actions-mcus.4798210/), body not readable), because the Watch 5 speaks the VeryFit protocol.

### S versus S4

They are separate parts: the [PSA certificate](https://products.psacertified.org/products/ats3085-ats3089-series) lists both. The one concrete difference I found is in Actions' [public SDK](https://github.com/lvgl/lv_port_actions_technology/tree/HEAD/action_technology_sdk/zephyr/boards/arm):

| SDK board | `CONFIG_PSRAM_SIZE` |
|---|---|
| `ats3085s4_dev_watch_ext_nor` | 4096 KB |
| `ats3085s_dev_watch_ext_nor` | 8192 KB |

The [vendor table](https://www.actionstech.com/index.php?id=3874&siteId=4) merges them as "ATS3085S(4)" with "1168KB + 4MB/8MB", which fits.

**This exposes a conflict.** Aggregators pair "S4" with "8 MB", but the SDK pairs S4 with 4 MB. Either the chip name or the RAM figure is probably wrong. An image linked for 8 MB would not be safe on a 4 MB part, so this must be settled before any firmware work.

### Chip family specifications

| Item | Value | Source |
|---|---|---|
| CPU | "MStar@202MHz"; the SDK builds it as Cortex-M33 (Armv8-M, Thumb-2, FPU) | Vendor table; SDK `Kconfig.series` |
| DSP | CEVA TL420 | PSA |
| GPU | 2D + 2.5D, JPEG decoder; VGLite-compatible API | Vendor table; SDK README |
| Internal RAM | 1168 KB | Vendor table |
| NOR flash | External | Vendor table |
| Bluetooth | 6.0 (vendor table) or 5.3 (PSA) | Sources conflict |
| Display buses | QSPI, SPI, dual SPI, 8080, JDI parallel | Vendor table |
| Package | QFN68, 7×7 mm | Vendor table |
| USB | 2.0 full speed, on the chip | PSA |

GSMchoice's "128 MHz" contradicts the vendor's 202 MHz. 128 MHz is the vendor figure for the lower ATS3085**L**.

## 1.3 Two findings that shape the project

**No obvious USB data path.** USB needs D+ and D− as well as power and ground. Two contacts normally carry only power. The DT No.1 modding and recovery work goes over USB through the charging cable, so it probably **cannot be reproduced on the Watch 5 without opening it** [I]. Check: count the contacts on your watch, and see whether a PC enumerates anything when it is docked.

**Storage is probably about 128 MB, not 4 GB.** A 30 MB music allowance fits 128 MB and is hard to square with 4 GB [I].

## 1.4 GNSS receiver: unidentified, Airoha is a plausible lead

iXBT reports an "EPO" update. EPO is MediaTek's assisted-GPS format ([format document](https://cdn-shop.adafruit.com/datasheets/GTop%20EPO%20Format%20and%20Protocol-v14.pdf)). Quectel says its LC76G module, built on the Airoha AG3352, also supports it (search extract; the page itself no longer loads). The Actions SDK ships a [`gps_ag3352b.c`](https://github.com/lvgl/lv_port_actions_technology/blob/HEAD/action_technology_sdk/zephyr/drivers/gps/gps_ag3352b.c) UART driver, plus TG9255 and CC1165W. That makes an AG3352-class part a reasonable hypothesis, not a fact.

## 1.5 Source conflicts

| Item | Conflict |
|---|---|
| Gyroscope | iXBT yes; G&W no |
| Ambient light sensor | G&W yes; FoneArena and Gadgetbyte no |
| Bluetooth | 5.3 in most; 5.4 in a [GSMArena data copy](https://github.com/fahimpyto/gsm_latest_data_full_automation/blob/HEAD/raw_data/Realme_Watch_5.json) |
| Storage | eMMC (GSMArena copy); 4 GB (G&W); 128 MB (Gadgetbyte) |

## 1.6 Not found

- `MS2502_V1.0`: no source I could read mentions it. It remains as you reported it.
- Display controller, touch controller, sensor part numbers, PMIC, board test pads, UART/SWD locations.
- A teardown of RMW2501.

## 1.7 FCC exhibits: the best source, currently inaccessible

The FCC **internal photos have been public since 2026-01-17**. Use the [FCC's official exhibit list](https://apps.fcc.gov/oetcf/eas/reports/ViewExhibitReport.cfm?mode=Exhibits&RequestTimeout=500&calledFromFrame=N&application_id=sx1qxBNoBRYYQbfUZiiRBw%3D%3D&fcc_id=2AUYFRMW2501): it loads without a security check, while the fccid.io mirror puts the documents behind one. **On 2026-12-22 the files themselves returned "access denied"**, both to automated access and to a manual click, so nobody on this project has viewed them. Worth retrying later or from another network. The useful ones are:

- **Internal Photos:** chip markings, flash, GNSS, test pads, board revision
- **SZ25040286E01 … FCC_EMC** (test report): may state hardware and software versions

Save them into this folder and they can be analysed directly.

## 1.8 NFC: closed access-card feature, not reachable from a custom app

Evidence gathered 2026-12-23. The watch has a 13.56 MHz NFC radio ([FCC NFC test report SZ25040286W03](https://fcc.report/FCC-ID/2AUYFRMW2501)), but it is not a general-purpose NFC interface that phone software can drive.

| Point | Finding | Confidence |
|---|---|---|
| Purpose | Access control and campus cards only; realme states it does **not** support payments, wallets or banking | A — manuals + reviews |
| Activation | Needs an enrolment step the owner cannot do alone: reviews cite an "M1 card reader", and the watch itself tells the user to bring it to a management office to activate access functions | B — review ([Fonearena](https://www.fonearena.com/blog/470586/realme-watch-5-review.html)), app screen ([iXBT](https://www.ixbt.com/mobile/realme-watch-5-review.html)) |
| Control path | Set up inside realme Link; the IDO platform exposes only an "e-card" capability flag and lets firmware store card content. No open command to read, write or emulate a card | B — [IDO function table](https://idoosmart.github.io/Native_GitBook/en/doc/IDOFunctionTable.html) |
| Regional gating | One regional realme Link build had the add-card feature switched off; availability varies by region | C — owner forum ([4PDA](https://4pda.to/forum/index.php?showtopic=1110791&st=920)) |
| From Watch Link | **Not reachable.** NFC is self-contained on the watch; nothing in the BLE protocol opens, reads or writes it. Gadgetbridge has no NFC code for this family | A — protocol review |

**What this means for the project.** NFC sits entirely inside the vendor firmware. Our Kotlin app talks to the watch over Bluetooth, and that channel carries no NFC command, so Watch Link cannot add, copy or trigger a card. Using NFC at all depends on realme Link and the enrolment step above. Changing how it works would require modifying the firmware, which the [firmware report](02-firmware.md) rates EXPERIMENTAL and the brief rules out without a verified recovery path.

Note on card copying: a watch like this stores a card's identifier after an enrolment step controlled by the building's own system. Cloning a card you are not authorised to duplicate is a separate matter from this research and is not covered here.
