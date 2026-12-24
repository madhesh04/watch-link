# Research Project: OpenWatch RMW2501 – Realme Watch 5 Firmware Reverse Engineering & Custom OS Exploration

## 1. Project Overview

I own a **Realme Watch 5 (Model: RMW2501)** and want to investigate whether its existing firmware can be extended, modified, or completely replaced with an open-source smartwatch operating system.

My goal is to explore the hardware and software limitations of this smartwatch and determine whether we can develop a more advanced smartwatch ecosystem with features such as GPS navigation, offline maps, third-party applications, custom interfaces, and additional functionality.

I do not want a generic list of smartwatch applications. I want a technically detailed investigation based on actual hardware specifications, firmware architecture, GitHub repositories, reverse-engineering projects, and documented compatibility evidence.

## 2. My Device Information

| Parameter | Details |
|---|---|
| Device | Realme Watch 5 |
| Model number | RMW2501 |
| Hardware revision (reported in regulatory documentation) | MS2502_V1.0 |
| Reported chipset | Actions Semiconductor ATS3085S4 – needs independent verification |
| Reported Bluetooth | Bluetooth 5.3 |
| Phone | Android |
| Firmware version | Not yet identified |
| Primary objective | Explore custom firmware, applications and alternative operating systems |

Important: Do not assume that ATS3085S4 and ATS3085S are identical firmware targets. Verify the exact chipset, hardware revision and software platform before recommending any firmware modification.

## 3. Primary Research Objectives

### A. Complete Hardware Investigation

Research the exact Realme Watch 5 RMW2501 hardware.

Investigate:

- Exact processor and chipset.
- CPU architecture and instruction set.
- RAM and flash storage.
- Display controller and resolution.
- Bluetooth chipset and BLE capabilities.
- GPS chipset and supported satellite systems.
- Sensors and their interfaces.
- Charging interface and exposed pins.
- Bootloader architecture.
- Debug interfaces, including UART, JTAG or SWD, if present.
- Hardware documentation, datasheets and regulatory filings.

For every specification, provide a reliable source and distinguish confirmed information from assumptions.

### B. Existing Firmware Investigation

Investigate the firmware currently running on the Realme Watch 5.

Find out:

- What operating system or RTOS does it use?
- Is it based on FreeRTOS, Glyphix, proprietary firmware or another platform?
- Does it support native applications?
- Is there an application runtime?
- What file formats are used for applications?
- How are watch faces packaged?
- How does firmware updating work?
- Is the firmware encrypted or signed?
- Can firmware images be extracted and analysed?
- Is the bootloader accessible?
- Is there a recovery or factory restoration mechanism?

Identify the actual firmware family rather than assuming it from the processor.

### C. GitHub Repository Investigation

Perform an extensive GitHub investigation.

Start with these repositories:

1. https://github.com/HighwayStar/iwf-tools
2. https://github.com/Freeyourgadget/Gadgetbridge
3. https://github.com/purrrock/PurrLaunch
4. https://github.com/purrrock/dtg1-map-tools
5. https://github.com/purrrock/ATS3085S_firmware_unpacker
6. https://github.com/InfiniTimeOrg/InfiniTime
7. https://github.com/wasp-os/wasp-os

Investigate each repository:

- What does it actually do?
- Which smartwatch models does it support?
- Which processor does it target?
- What firmware architecture does it expect?
- Is it compatible with RMW2501?
- Can its source code be adapted?
- Does it provide firmware modification, application installation, map rendering or only watch-face customization?
- Are there active forks, recent commits, issues or successful device demonstrations?

Also discover additional repositories using searches such as:

- RMW2501 firmware
- Realme Watch 5 reverse engineering
- Realme Watch 5 custom firmware
- Realme Watch 5 custom OS
- ATS3085S smartwatch firmware
- ATS3085S application development
- Glyphix smartwatch SDK
- Actions Semiconductor wearable development
- Realme Watch 5 Bluetooth protocol

Do not invent repositories or claim compatibility without evidence.

### D. Alternative Smartwatch Operating Systems

Investigate whether any existing open-source operating system can run on this hardware.

Consider:

- FreeRTOS-based firmware.
- Zephyr RTOS.
- InfiniTime.
- Wasp-os.
- Glyphix.
- MicroEJ VEE Wear.
- Other embedded smartwatch platforms.

For each, explain:

1. Hardware requirements.
2. Supported processor architectures.
3. Display driver requirements.
4. Bluetooth requirements.
5. Sensor integration.
6. GPS support.
7. Memory requirements.
8. Porting difficulty.
9. Whether a working RMW2501 port exists.

Provide a compatibility matrix.

Do not confuse an application framework with a complete operating system.

### E. Custom Applications and Watch Faces

Investigate whether we can:

- Create custom watch faces.
- Install third-party applications.
- Develop a custom launcher.
- Replace the default interface.
- Create custom menus.
- Access device sensors.
- Read GPS information.
- Display information received from an Android phone.
- Run background services.

Investigate the `.iwf` file format and the tools available for editing and uploading custom watch faces.

Determine whether the application installation process used by PurrLaunch or related projects can be adapted to RMW2501.

### F. GPS, Maps and Navigation

This is one of my most important requirements.

I want to explore whether we can implement:

- Live GPS location.
- Route recording.
- GPX import and export.
- OpenStreetMap integration.
- Offline map tiles.
- Map rendering directly on the watch.
- Turn-by-turn navigation.
- Distance and direction indicators.
- Location sharing with an Android phone.
- Navigation notifications.
- Compass-based direction.

Investigate whether the watch can render maps independently or whether it must receive rendered map images or navigation instructions from the phone.

Compare these architectures:

1. Native offline map rendering on the watch.
2. Android phone renders maps and sends instructions to the watch.
3. Android phone sends map tiles to the watch.
4. Hybrid GPS and navigation architecture.

Explain which is technically realistic given the device's memory, processor, display and firmware.

### G. Bluetooth and Android Integration

Investigate Gadgetbridge's Realme Watch 5 support.

Determine:

- Which BLE services and characteristics are used.
- How the watch communicates with Android.
- Whether notifications can be sent through custom software.
- Whether GPS information can be synchronized.
- Whether custom data can be transmitted.
- Whether a custom Android companion application can be built.

I want to understand the possibility of creating my own Android application using Kotlin and Bluetooth Low Energy.

## 4. Reverse Engineering Investigation

Develop a safe, step-by-step reverse-engineering strategy.

Investigate:

1. Firmware acquisition.
2. Firmware backup.
3. Firmware file format identification.
4. Firmware unpacking.
5. Binary analysis.
6. Application runtime identification.
7. Bluetooth protocol analysis.
8. Bootloader analysis.
9. Display and sensor driver identification.
10. Firmware modification possibilities.

Recommend tools such as:

- Ghidra.
- Binwalk.
- Wireshark.
- nRF Connect.
- Python.
- JADX, if relevant.
- Serial debugging tools.
- Appropriate embedded development toolchains.

Clearly separate read-only analysis from operations that modify device firmware.

Do not recommend undocumented flashing, bootloader unlocking or writing to unknown BLE characteristics without a verified recovery procedure.

## 5. Development Roadmap

Create a realistic phased development roadmap.

**Phase 1: Hardware identification**
- Verify chipset.
- Identify hardware revision.
- Identify firmware version.
- Find datasheets and technical documentation.

**Phase 2: Firmware research**
- Obtain official firmware safely.
- Inspect firmware packaging.
- Identify operating system and runtime.
- Determine bootloader accessibility.

**Phase 3: Communication research**
- Investigate Gadgetbridge.
- Analyse BLE communication.
- Understand sensor and GPS data transfer.

**Phase 4: Custom applications**
- Investigate application installation.
- Create a basic custom application if supported.
- Explore launcher and UI modifications.

**Phase 5: Navigation**
- Develop GPS functionality.
- Integrate OpenStreetMap.
- Experiment with offline maps and GPX.

**Phase 6: Custom firmware**
- Investigate compatible RTOS and embedded frameworks.
- Determine whether a custom firmware port is possible.
- Develop a recovery and rollback strategy.

**Phase 7: Alternative OS**
- Assess whether a complete OS replacement is realistic.
- Document hardware drivers and missing functionality.
- Produce a technical proof of concept if feasible.

For each phase, provide:
- Objectives.
- Prerequisites.
- Tools.
- GitHub repositories.
- Expected output.
- Risks.
- Estimated difficulty.
- Estimated time.

## 6. Required Final Deliverables

I want the investigation to produce:

1. A complete hardware specification report.
2. A firmware architecture analysis.
3. A GitHub repository comparison.
4. An operating-system compatibility matrix.
5. A reverse-engineering feasibility report.
6. A GPS and offline map implementation proposal.
7. A custom Android companion architecture.
8. A phased development roadmap.
9. A list of required hardware and software tools.
10. A final feasibility assessment.

Classify every major feature as:

- CONFIRMED: Demonstrated on the exact Realme Watch 5.
- LIKELY: Supported by strong evidence, but not yet tested.
- EXPERIMENTAL: Requires reverse engineering or porting.
- UNCONFIRMED: Insufficient technical evidence.
- NOT FEASIBLE: Hardware or architectural limitations prevent implementation.

## 7. Research Quality Requirements

These requirements are extremely important:

- Browse the web and GitHub extensively.
- Prioritize official documentation, source code, datasheets and actual developer experiments.
- Provide direct GitHub repository links.
- Inspect repository README files, source code, release history and issues.
- Verify whether projects are maintained.
- Cite every important technical claim.
- Never confuse a related smartwatch's compatibility with RMW2501 compatibility.
- Do not assume that having the same processor means firmware is interchangeable.
- Do not invent chipset specifications, firmware features or successful modifications.
- Explicitly state where information is unavailable.
- Distinguish facts, hypotheses and proposed experiments.

## 8. My Ultimate Vision

I want to explore whether the Realme Watch 5 can become an open-source smartwatch development platform.

My ideal outcome would be a smartwatch with:

- A custom operating system or firmware.
- Custom applications.
- GPS tracking.
- Offline maps.
- Navigation.
- Custom watch faces.
- Advanced notifications.
- Health monitoring.
- Android integration.
- A customizable user interface.

I understand that a complete OS replacement may not be possible. However, I want to investigate every technically viable route before concluding that.

**Start with the exact RMW2501 hardware and firmware identification. Do not jump directly to recommending an alternative operating system. First establish the hardware compatibility, then investigate the software architecture, and finally propose an implementation strategy.**

Act as a senior embedded systems engineer and firmware reverse-engineering researcher. Produce a detailed, evidence-based technical investigation rather than a superficial overview.