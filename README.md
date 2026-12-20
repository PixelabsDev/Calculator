# 📱 Pixelabs Calculator

<div align="center">

[![Google Play](https://img.shields.io/badge/Google_Play-Production_Live-34A853?style=for-the-badge&logo=googleplay&logoColor=white)](https://play.google.com/store/apps/details?id=com.aistudio.calculator.gtypxz)
[![F-Droid](https://img.shields.io/badge/F--Droid-Repository_Available-1976D2?style=for-the-badge&logo=fdroid&logoColor=white)](https://fdroid.pixelabs.in/)
![GitHub Workflow Status](https://img.shields.io/github/actions/workflow/status/PixelabsDev/Calculator/deploy.yml?branch=main&label=CI%2FCD%20Release&logo=githubactions&logoColor=white&style=for-the-badge)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Privacy](https://img.shields.io/badge/Privacy-100%25%20Offline-00C853?style=for-the-badge&logo=shieldcheck&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)

<p align="center">
  <b>A modern, privacy-first, offline Android calculator crafted with Jetpack Compose, Material You design, and an enterprise zero-touch CI/CD release pipeline.</b>
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.aistudio.calculator.gtypxz">
    <img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="58">
  </a>
</p>

[**Google Play**](https://play.google.com/store/apps/details?id=com.aistudio.calculator.gtypxz) • [**F-Droid Repository**](https://fdroid.pixelabs.in/) • [**Pixelabs Website**](https://pixelabs.in) • [**Legal & Privacy**](https://policies.pixelabs.in/) • [**Features**](#-features) • [**Architecture**](#-architecture--tech-stack) • [**DevOps & CI/CD**](#-enterprise-devops--cicd)

</div>

---

## 📲 Download & Availability

Pixelabs Calculator is officially published and live in **Production** on Google Play, as well as distributed via independent open-source channels:

| Channel | Availability | Link / Details | Rating |
|---|---|---|---|
| **Google Play** | **Production (Public Live)** | [**Get it on Google Play**](https://play.google.com/store/apps/details?id=com.aistudio.calculator.gtypxz)<br>`com.aistudio.calculator.gtypxz` | **Rated for 3+** |
| **Pixelabs F-Droid** | Official FOSS Repository | [**fdroid.pixelabs.in**](https://fdroid.pixelabs.in/)<br>Fingerprint: `3C3E9EF8F74E8E057FA0EA4965D19DE1E6A223719D0B2D6870FDC59F6B20B55E` | Open Source |
| **GitHub Releases** | Direct Artifacts | [**Releases**](https://github.com/PixelabsDev/Calculator/releases)<br>Universal `.apk`, Release `.aab`, mapping, dependency inventory | FOSS |

### Updating an existing installation

For a GitHub installation, download the newest `calculator-v…-universal.apk` from [GitHub Releases](https://github.com/PixelabsDev/Calculator/releases/latest). Open it and choose **Update**. Keep the existing installation to preserve its history.

For Google Play or F-Droid installations, update through the original channel. Other distributors and Actions debug builds may use different signing keys. If Android rejects an update, record the installed version, its source, the new APK filename and the exact installer error before considering removal. Uninstalling clears local data.

> [!NOTE]
> Pixelabs Calculator is officially published under developer name **PixelabsDev** on Google Play. It features strict 100% offline mathematical execution, zero background analytics, zero advertising SDKs, and full Google Play policy compliance.

---

## ✨ Features

### 🎨 Material You & Expressive Motion
- **Dynamic Theming**: Adapts seamlessly to System, Dark, and Light themes with Material 3 color harmony.
- **Organic Stadium Oval Keypad**: Smooth horizontal stadium/capsule key geometries engineered for thumb ergonomics.
- **Fluid Spring Animations**: Micro-interactions powered by Compose physics springs and animated elevation.
- **Haptic Feedback**: Tactile vibrations distinguishing light inputs from heavy evaluations (`=`, `AC`).

### 📐 Powerful Scientific Engine
- **Trigonometry**: Sine, Cosine, Tangent, and their inverse functions ($\arcsin$, $\arccos$, $\arctan$).
- **Angle Modes**: Instant toggle between Radians (`RAD`) and Degrees (`DEG`).
- **Advanced Mathematics**: Natural logarithms ($\ln$), common logarithms ($\log$), powers ($x^y$), square roots ($\sqrt{x}$), factorials ($!$), constants ($\pi$, $e$).
- **Smart Expression Parser**: Implicit multiplication (`2(3)`, `2π`), postfix percent (10% means 0.1), and automatic parenthesis balancing.

### 🔄 Adaptive Dual-Orientation Architecture
- **Portrait Experience**: Focused daily calculation keypad with a smooth expandable scientific drawer and history sheet.
- **Ergonomic Landscape Experience**:
  - Dedicated top horizontal display with auto-scrolling expression input and real-time evaluated preview.
  - **3 + 4 Grid Architecture**: 3 columns of scientific functions paired with 4 columns of primary numeric operators.
  - **Collapsible Scientific Panel**: Smoothly toggle between full scientific mode and an expanded basic numeric keypad with fluid width transitions.

### 📜 Calculation History
- Room preserves previous calculations during the schema upgrade. The drawer starts with the latest 100 rows and loads earlier results as you scroll.
- Trigonometric calculations show the original DEG or RAD mode. Recalling them restores that mode. Older entries without this information use your current mode.
- When an answer has been shortened to fit the display, continuing the calculation can show the original expression in parentheses to retain precision.
- Tap any past expression to recall it directly into the active calculation canvas.
- Quick history wipe with haptic confirmation.

### 🔒 Privacy-First Guarantee
- **100% Offline Core**: Calculations work without a connection. INTERNET is used for feedback submissions.
- **Zero Background Tracking**: No third-party ad networks, no analytics trackers, no telemetry SDKs.
- **Voluntary User Feedback**: User-initiated feedback modal with explicit opt-in consent and optional diagnostic toggles.

---

## 🏗 Architecture & Tech Stack

```
Calculator
├── app/
│   ├── src/main/java/com/example/
│   │   ├── MainActivity.kt               # Jetpack Compose UI & Adaptive Layouts
│   │   ├── calculator/
│   │   │   ├── CalculatorViewModel.kt    # State management & expression orchestration
│   │   │   └── ExpressionParser.kt       # Deterministic recursive-descent math engine
│   │   └── data/
│   │       └── HistoryEntity.kt           # Local calculation history data model
│   └── src/test/                         # Comprehensive unit & Robolectric test suite
├── scripts/
│   ├── compute-version.py               # Monotonic SemVer calculation engine
│   ├── generate-changelog.py            # Automated Conventional Commit changelog
│   └── bundle_debug_symbols.py          # Native debug symbols & mapping packager
└── .github/workflows/
    ├── deploy.yml                       # Production-grade Release CI/CD workflow
    ├── build-test-apk.yml               # Continuous Integration Debug Build & Test
    └── sync-store-assets.yml            # Play Store Assets & Metadata Sync
```

| Layer | Technology |
|---|---|
| **Language** | Kotlin 2.0+ |
| **UI Framework** | Jetpack Compose (BOM 2026.06.01) |
| **Design System** | Material Design 3 (Material You) |
| **Architecture** | MVVM (Model-View-ViewModel) + Single Source of Truth |
| **Asynchronous** | Kotlin Coroutines & `StateFlow` |
| **Testing** | JUnit 4, Robolectric, Roborazzi Screenshot Testing |
| **Build System** | Gradle 9.3.1 + Android Gradle Plugin 9.1.1 (Configuration Cache enabled) |

---

## Building and publishing a release

[Build and test](.github/workflows/build-test-apk.yml) checks pull requests with both JVM variants, lint, baseline profile compilation, the debug APK, Python release checks and the feedback Worker tests. Compose UI tests use the debug-only test activity. The release JVM suite covers calculation, state and persistence. Debug installs use a separate application ID ending in `.debug` and the standard debug key.

[The APK update check](.github/workflows/apk-upgrade.yml) exercises two signed GitHub releases on APIs 24 and 35 when the update tooling changes. The emulator computes 7 + 8, checks history, installs the update without uninstalling and verifies the same history again.

[The release workflow](.github/workflows/deploy.yml) runs on main. Publication and Play listing updates share a concurrency group.

1. Version selection follows conventional commit subjects. The version name must exceed every reserved release tag. The Android code is at least `major × 10000 + minor × 100 + patch` and exceeds the published APK code and the local 190902 baseline. Manual overrides must satisfy the same monotonicity checks.
2. Gitleaks scans commits. Gradle resolves the app's release runtime components and generates a text inventory. Trivy scans a CycloneDX inventory of those components. Missing scan coverage, HIGH or CRITICAL findings and detected secrets stop the build.
3. Signing requires the original keystore in `ANDROID_KEYSTORE_BASE64` or `KEYSTORE_BASE64`. Configure `STORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` for that key. Never generate a replacement for an existing app. The workflow checks the 10 MiB AAB limit, APK package, certificate, version, permission list and license assets. The actual signed candidate must retain history through an Android 15 upgrade.
4. A separate job attests the verified APK and AAB and creates a new GitHub release at the tested commit with the R8 mapping and dependency inventories. The optional native archive is produced only for symbol metadata supplied by the Android build.
5. Google Play receives the same verified bundle on the **internal** track by default. The Play job requires `PLAY_STORE_JSON_KEY` or `PLAY_SERVICE_ACCOUNT_JSON`. If only Play fails, rerun failed jobs within the 30-day artifact window. Do not rebuild under a published tag. Configure deployment restrictions for the `play-production` environment and require the **Build, Lint & Test** check on main in repository settings.

The [manual listing workflow](.github/workflows/sync-store-assets.yml) validates a Play edit, then discards it for a dry run or commits it and verifies the screenshot hashes. The [feedback Worker](feedback-worker/README.md) has a separate deployment.

---

## 🛠 Building & Testing

### Prerequisites
- **JDK 17** (OpenJDK or Amazon Corretto)
- **Android SDK** (API Level 36.1, Build Tools 36.0.0)

### Local Build Steps

1. **Clone the repository**:
   ```bash
   git clone https://github.com/PixelabsDev/Calculator.git
   cd Calculator
   ```

2. **Configure SDK Path**:
   Create a `local.properties` file in the root directory:
   ```properties
   sdk.dir=/path/to/your/android-sdk
   ```

3. **Run Unit Tests**:
   ```bash
   ./gradlew unitTestGate
   ```

4. **Run Android Lint**:
   ```bash
   ./gradlew lintDebug lintRelease
   ```

5. **Assemble Debug APK**:
   ```bash
   ./gradlew assembleDebug
   ```
   The generated APK will be located at `app/build/outputs/apk/debug/app-debug.apk`.

---

## 📄 Privacy Policy & Compliance

Pixelabs Calculator is engineered with privacy as a foundational principle. It is fully compliant with Google Play Store Developer policies and international data protection standards:
- **100% Offline Calculations**: All formulas, trigonometry, arithmetic, and evaluations run locally on the device CPU.
- **Zero Background Tracking**: No third-party ad networks, no analytics trackers, and zero telemetry SDKs.
- **Voluntary User Feedback**: In-app feedback submissions require explicit, voluntary user opt-in consent with transparent diagnostics toggles.
- **Central Legal & Trust Center**: [https://policies.pixelabs.in/](https://policies.pixelabs.in/)
- **Calculator Privacy Policy**: [https://policies.pixelabs.in/calculator/privacy.html](https://policies.pixelabs.in/calculator/privacy.html)
- **Calculator Terms & Conditions**: [https://policies.pixelabs.in/calculator/terms.html](https://policies.pixelabs.in/calculator/terms.html)
- **Direct Policy URL**: [https://policies.pixelabs.in/privacy.html](https://policies.pixelabs.in/privacy.html) (direct link for Google Play Console)

---

## 👨‍💻 Author & Organization

Crafted with precision by **Pixelabs**.
- **Website**: [https://pixelabs.in](https://pixelabs.in)
- **Email**: [hello@pixelabs.in](mailto:hello@pixelabs.in)
- **Developer**: Pixelabs Utility Division

---

## 🙏 Open-Source Credits & Third-Party Notices

Pixelabs Calculator gratefully builds upon open-source software:

- **Constructive Real Arithmetic (`com.hp.creals` / AOSP `platform/external/crcalc`)**
  - **Engine:** Lazy arbitrary-precision constructive real arithmetic (`CR.java`, `UnaryCRFunction.java`, `StringFloatRep.java`), bundled dependency-free under `app/src/main/java/in/pixelabs/calculator/math/creals/`.
  - **Author & Copyright Holders:** Authored by **Hans-J. Boehm**; Copyright © 1999 **Silicon Graphics, Inc. (SGI)**; Copyright © 2001–2004 **Hewlett-Packard Company / Hewlett-Packard Development Company, L.P.**; Android Open Source Project additions Copyright © 2015 **The Android Open Source Project (AOSP)**.
  - **License:** [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0) and upstream SGI / Hewlett-Packard permissive notices. Full copyright, disclaimer, and license text is included in [NOTICE](NOTICE) and published at [policies.pixelabs.in/calculator/license.html](https://policies.pixelabs.in/calculator/license.html).
- **Android Platform & Kotlin Libraries:** Jetpack Compose, Material 3, Room, AndroidX Core/Lifecycle (Apache License 2.0, Google LLC), and Kotlin / Kotlin Coroutines (Apache License 2.0, JetBrains s.r.o. and Kotlin Foundation).

---

## ⚖️ License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details. Third-party components retain their respective licenses as documented in [NOTICE](NOTICE).
