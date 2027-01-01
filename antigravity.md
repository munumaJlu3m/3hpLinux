# 3hpLinux — Handoff Context for Antigravity

> Read this entire file before touching any code. It reflects the verified state of `3hpLinux` (`https://github.com/munumaJlu3m/3hpLinux`, branch `main`) as of **2027-01-01 (v1.4.0)**.

## 1. Project Identity & Environment

- **Project name**: `3hpLinux`
- **Repository**: `https://github.com/munumaJlu3m/3hpLinux` (`main`, public)
- **Package / Namespace**: `com.munumaJlu3m.linux3hp`
- **Developer**: `munumaJlu3m`
- **Current version**: `versionCode = 5`, `versionName = "1.4.0"` (`app/build.gradle.kts`)
- **Android SDK / NDK / Build**:
  - `compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`
  - `ndkVersion = "28.2.13676358"`, CMake `3.22.1` (`-DANDROID_STL=none`)
  - AGP `8.7.3`, Kotlin `2.0.21`, Compose BOM `2025.08.00`, Coroutines `1.9.0`
  - Key deps: `commons-compress:1.21`, `xz:1.10`, `zstd-jni:1.5.7-12@aar`, `documentfile:1.0.1`, `mwiede/jsch:2.28.10`, `shizuku:api/provider:13.1.5`, `junit:4.13.2`, `org.json:20240303`
  - ABIs: `splits.abi` produces `arm64-v8a` and `x86_64` (`isUniversalApk = false`)
  - R8 minification + resource shrinking enabled for `release`; `lint { checkReleaseBuilds = false }`
- **Host Android tools** (set `ANDROID_SDK_ROOT` on a new machine):
  - `adb`: `$ANDROID_SDK_ROOT/platform-tools/adb`
  - `apksigner`: `$ANDROID_SDK_ROOT/build-tools/35.0.0/apksigner`
  - `emulator`: `$ANDROID_SDK_ROOT/emulator/emulator`
  - Test AVD used previously: Android 15 `x86_64` (`1080x2400`, with a `displayCutout` top inset of `128px`), run headless via `-no-window -no-audio -gpu swiftshader_indirect -no-boot-anim`
- **Release signing** (keep keystore and passwords outside git — never commit them):
  - `app/build.gradle.kts` reads either environment variables (`THREEP_KEYSTORE_PATH`, `THREEP_KEYSTORE_PASSWORD`, `THREEP_KEY_ALIAS`, `THREEP_KEY_PASSWORD`) or gitignored `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
  - Original release cert public fingerprint: `CN=3hpLinux, OU=munumaJlu3m`, SHA-256 `57f3ab13bf45f62a38de35592e377338fa98fa11d3bb24f7431ff97a8c8efffa`
  - Release APK outputs (gitignored): `app/build/outputs/apk/release/app-arm64-v8a-release.apk` (`13M`), `app/build/outputs/apk/release/app-x86_64-release.apk` (`13M`)
- **Unit tests**: `15/15` passing (`app/src/test/java/com/munumaJlu3m/linux3hp/DistroAndMirrorTest.kt`)
- **Screenshots**: `54` files in `docs/screens/` indexed in `screens.md`

## 2. Build & Verify From a Fresh Clone

1. Install JDK 17+, Android SDK (`platforms;android-35`, `build-tools;35.0.0`), NDK `28.2.13676358`, and CMake `3.22.1`.
2. Export `ANDROID_SDK_ROOT` or create gitignored `local.properties`:
   ```properties
   sdk.dir=/path/to/Android/Sdk
   ```
3. Run unit tests and build debug APKs:
   ```bash
   ./gradlew testDebugUnitTest --no-daemon
   ./gradlew assembleDebug --no-daemon
   ```
4. Build and verify signed release APKs (with `keystore.properties` or `THREEP_*` env vars):
   ```bash
   ./gradlew testDebugUnitTest assembleRelease --no-daemon
   apksigner verify --print-certs app/build/outputs/apk/release/app-arm64-v8a-release.apk
   apksigner verify --print-certs app/build/outputs/apk/release/app-x86_64-release.apk
   ```
5. Prebuilt native libraries (`libXlorie.so`, `libproot*.so`, `libvirgl*.so`) are already committed in `app/src/main/jniLibs/{arm64-v8a,x86_64}/`, and bundled rootfs/xkb archives are committed in `app/src/main/assets/`. To rebuild `libXlorie.so` and `libproot*.so` from upstream Termux sources:
   ```bash
   ./native/build-native.sh
   ```
6. Note: `gradle/wrapper/gradle-wrapper.jar` is tracked in git (`!gradle/wrapper/gradle-wrapper.jar` in `.gitignore`). CI workflow lives in `.github/workflows/android.yml`.

## 3. Strict Standing Rules (NEVER violate)

1. **ZERO comments** (`//`, `/* */`, `<!-- -->`) anywhere inside `app/src/` (Kotlin, XML, C). Keep code clean. (Shell globs like `/*`, MIME `"*/*"`, and URLs like `https://` are fine.)
2. **Dark theme naming**: Never use display-panel marketing terms in UI strings, code, or docs. Always refer to the dark appearance strictly as Dark theme / тёмная тема.
3. **Design**: Strict minimalist high-contrast monochrome Dark (`#000000`) and Light (`#FFFFFF`) themes with rounded pills, no visual clutter, no redundant buttons or filler text.
4. **Languages**: English (`en`) is always default. Maintain **exact key parity** across all 5 locales with zero duplicates and zero Cyrillic in `values/strings.xml`:
   - `app/src/main/res/values/strings.xml`
   - `app/src/main/res/values-ru/strings.xml`
   - `app/src/main/res/values-es/strings.xml`
   - `app/src/main/res/values-zh-rCN/strings.xml`
   - `app/src/main/res/values-de/strings.xml`
   - Current count: **257 keys** across all 5 locales.
5. **Security**: Never commit `keystore.properties`, `*.jks`, `*.keystore`, `local.properties`, `*.apk`, tokens, or passwords.
6. **Communication**: Reply to the user in **Russian**, concise, with clickable `file://` links. Never claim something was verified unless actually run and observed.

## 4. Repository Structure

### Kotlin Source (`app/src/main/java/com/munumaJlu3m/linux3hp/`)
- Entry & Services: `App.kt`, `MainActivity.kt`, `service/LinuxSessionService.kt`, `service/X11ServerService.kt`
- Core (`core/`):
  - `ArchiveExtractor.kt`, `AudioBridge.kt`, `AudioServer.kt`, `DiagnosticsDoctor.kt`
  - `DistroCatalog.kt` (`57` distros incl. offline Alpine 3.25, Alpine 3.22–3.24, BusyBox 1.38.0, Ubuntu, Debian, Kali, Arch, Fedora, Linux Mint, Rocky, AlmaLinux, CentOS Stream, Oracle Linux, openSUSE, ALT Linux, Void, Gentoo, Devuan, CachyOS, Slackware, Plamo, OpenWrt, FreeBSD 14.4–15.2, NetBSD 11.0–11.1)
  - `DistroModels.kt` (`13` browsers GUI+CLI, `14` terminals, `slimInstall`, `isCompressed`, `autoFastestMirror`)
  - `GpuDriverManager.kt`, `H264StreamEncoder.kt`, `HidpiScaler.kt`, `Localization.kt`
  - `MirrorBenchmark.kt` (`20` mirrors across `LXC`, `ALPINE`, `DEBIAN`, `ARCH`, `FREEBSD`, `NETBSD`, ranged `GET` speed probing)
  - `MirrorResolver.kt`, `PackageInstallerBridge.kt`, `PhantomKillerHelper.kt`, `PowerThermalManager.kt`
  - `ProcessPortManager.kt`, `PtyBridge.kt`, `RemoteDisplayServer.kt`, `ResourceMonitor.kt`
  - `RootDetector.kt`, `RootfsInstaller.kt`, `RuntimeEngine.kt`, `SessionCoordinator.kt`
  - `SettingsStore.kt`, `SftpClient.kt`, `ShareBridge.kt`, `SnapshotManager.kt`
  - `StorageManager.kt`, `TerminalBuffer.kt`, `UsbPassthroughManager.kt`
- UI Components (`ui/components/`):
  - `AppSheet.kt` (custom `Dialog`-based bottom sheet with no swipe-to-dismiss and explicit `×` close button)
  - `DiagnosticsSheet.kt`, `DistroGlyph.kt`, `DistroInfoSheet.kt`, `FileManagerSheet.kt`
  - `FloatingKeyPad.kt`, `GpuDriversSheet.kt`, `MirrorBenchmarkSheet.kt`, `OptionGroup.kt`
  - `PackageInstallDialog.kt`, `PhantomKillerSheet.kt`, `RemoteDisplaySheet.kt`, `SettingsSheet.kt`
  - `SharedFoldersSheet.kt`, `ShareTargetDialog.kt`, `SparklineChart.kt`, `TaskManagerSheet.kt`
  - `TerminalView.kt`, `UsbDevicesSheet.kt`, `VirtualMousePad.kt`
- Screens (`ui/screens/`):
  - `ExternalDisplayPresentation.kt`, `HomeScreen.kt`, `InstallSetupScreen.kt`, `WelcomeScreen.kt`, `WorkspaceScreen.kt`
- Theme (`ui/theme/`): `Color.kt`, `Theme.kt`
- VNC (`vnc/`): `VncClient.kt`, `VncSurfaceView.kt`
- X11 (`x11/`): `X11BridgeHost.kt`, `X11ServerEntry.kt`, `X11SurfaceView.kt`, `X11TouchController.kt`

### AIDL, Native, Prebuilt & Assets
- `app/src/main/aidl/com/munumaJlu3m/linux3hp/x11/IX11CmdEntry.aidl`
- `app/src/main/cpp/`: `CMakeLists.txt`, `pty_bridge.c`, `audio_bridge.c`
- `app/src/main/jniLibs/{arm64-v8a,x86_64}/`: `libproot.so`, `libproot-loader.so`, `libproot-loader32.so`, `libvirglrenderer.so`, `libvirgl_server.so`, `libXlorie.so`
- `app/src/main/assets/`: `rootfs/alpine-aarch64.tgz` (`3.9M`), `rootfs/alpine-x86_64.tgz` (`3.6M`), `xkb.tgz` (`553K`)
- `native/build-native.sh`: rebuild script for `libXlorie.so` and `libproot*.so`

### Docs & CI
- `README.md`, `screens.md`, `docs/screens/01-*` .. `54-*`
- `LICENSE` (GPL-3.0), `CONTRIBUTING.md`, `THIRD_PARTY_NOTICES.md`
- `.github/workflows/android.yml`, `.github/ISSUE_TEMPLATE/`, `.github/PULL_REQUEST_TEMPLATE.md`

## 5. Summary of Implemented Features (through v1.4.0)

- **v1.0.0–v1.3.0**: Offline Alpine 3.25 minirootfs, PRoot (`seccomp`, `--link2symlink`, `--sysvipc`) & root `chroot`, embedded Xlorie X11, VirGL/Turnip+Zink, touchpad/direct touch/floating keys, FreeBSD/NetBSD QEMU VMs with built-in RFB 3.8 VNC + serial console, `fastfetch`, 5 locales, `.tar.zst` snapshots/export/import, removable storage & root `ext4` quota option, AAudio PCM bridge, shared folders/SAF, Share intents, Local + SFTP file manager (`JSch`), 4 virtual desktops, `VirtualMousePad`, volume/gamepad bindings, external monitor `Presentation`, GPU driver manager, `cruor-wm` Wayland profile, USB/OTG Serial bridge, Split-View, `.deb`/`.AppImage`/`.flatpak` wizard, HiDPI profiles, H.264/WebCodecs + MJPEG remote cast, thermal throttling, Task Manager & ports, XKB switcher, Diagnostics Doctor + Auto-Fix, Shizuku `PhantomKillerHelper`.
- **v1.4.0 (including commit `09c44f5`)**:
  - **Alpine XFCE fixed**: `/usr/local/share/3hp-faccessat.c` compiled to `/usr/local/lib/lib3hp_faccessat.so` (`~4.7 KB`) via temporary `apk add --virtual .3hp-shim tcc musl-dev && apk del .3hp-shim`, exported via `LD_PRELOAD` in `3hplinux-xsession.sh` to fix `GLib 2.90` + `musl` + `PRoot` `faccessat` `EINVAL`. Fixed missing `Apps` menu & `Browser` icons (`org.xfce.webbrowser`, `org.xfce.panel.applicationsmenu`, `adwaita-icon-theme`, `adwaita-xfce-icon-theme`, `hicolor-icon-theme`).
  - **`cruor-wm v0.6.6`**: updated deps (`wlroots0.20-dev`, etc.) and launcher (`cruor-wm-session`, `THREEP_XKB_LAYOUT`).
  - **FreeBSD & NetBSD desktop selection**: GUI/DE/browser/shell/terminal pickers, auto-bump QEMU RAM to `2048 MB`, `/vm/provision-bsd.sh`, `Install BSD desktop` HUD item.
  - **Immersive edge-to-edge behind display cutout**: hides status/nav bars with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`, sets `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (API 30+; `SHORT_EDGES` API 28–29), removes `surfaceInsets` and top opaque `Spacer` in fullscreen mode while keeping `displayCutout` padding only on HUD/keypads.
  - **Low-latency browser remote control**: persistent `/ws-input` WebSocket (`tcpNoDelay`) for MJPEG over plain HTTP, exponential reconnect backoff, Pointer Events (`pointerdown`/`move`/`up`/`cancel`, `touch-action: none`, `setPointerCapture`), fixed button mapping (`1=left`, `2=middle`, `3=right`; VNC maps `2->2`, `3->4`), `compositionstart`/`compositionend`, `Ctrl+V` bypass before `e.preventDefault()`, `Type` box, `Ctrl+C`/`Ctrl+V`/`Alt+Tab`/`Super`, `LMB`/`RMB` toggle.
  - **Locale & sheet fixes**: `MainActivity.attachBaseContext()` applies saved language so `Popup`/`Dialog`/`DropdownMenu` never mix locales; `saveSettingsNow()` + single `recreate()` on language change; all 11 bottom sheets migrated from `ModalBottomSheet` to `AppSheet` (no accidental swipe-to-dismiss).
  - **Home & Setup UX**: removed duplicate `Info`/`Stop` items from `...` menu; cancelable `Clone` (`×` cleans draft and partial copy); vertical distro picker (`57` distros, featured top-5 `Alpine 3.25`, `Ubuntu 24.04 Noble`, `Debian 13 Trixie`, `Arch Linux`, `Fedora 44`, `Show all (57)` toggle); `13` browsers (GUI+CLI) and `14` terminals.
  - **Fastest mirrors**: `20` live-checked mirrors across `LXC`, `ALPINE`, `DEBIAN`, `ARCH`, `FREEBSD`, `NETBSD`; ranged `GET` (`0..131071` bytes) throughput probing (`speedKbps` + `latencyMs`), auto-selection cached 15 min, applied to downloads and guest repo configs (`apk`/`apt`/`pacman`).
  - **Storage & compression**: `App storage` breakdown + `Clear cache` in Settings; `Compact install (strip docs & caches)` toggle (default ON); cold Zstd level-6 compression (`compressed.tar.zst`) with late-cancel guard before deleting raw files. Verified live on Alpine 3.25 · XFCE: `1.28 GB -> 440 MB` (`-66%`) in `55s`, decompress in `8s`.

## 6. Verified Live vs Not Yet Verified on Real Hardware

- **Verified live on Android 15 `x86_64` emulator (SwiftShader, `1080x2400`, `128px` top cutout)**:
  - Fresh Alpine 3.25 · XFCE install, `lib3hp_faccessat.so`, populated `Apps` menu & `Application Finder`, browser icon.
  - Edge-to-edge XFCE behind top display cutout (no black bar), transient bar swipe, bar restoration on Home.
  - `AppSheet` Settings scroll up/down without dismiss, `App storage` breakdown, clean English and Russian UI with zero mixed strings.
  - Deduped `...` menu in English, cancelable `Clone`, `Compress`/`Decompress` (`.tar.zst` `-66%`).
  - Vertical distro list (`57`), `13` browsers, `14` terminals, `Compact install` toggle.
  - Live `Mirror Benchmark` throughput measurements across `20` mirrors (`TUNA Debian 15.6 MB/s`, `Yandex Arch 10.4 MB/s`, `NJU Alpine 9.8 MB/s`).
  - Live browser cast via `adb forward tcp:8080 tcp:8080`: `GET /`, `GET /frame.jpg`, RFC 6455 `/ws-input` `101` handshake + `ping/pong`, live right-click opening XFCE context menu.
- **NOT verified on physical hardware yet**:
  - Hardware `H.264`/WebCodecs streaming & `Turnip + Zink` (Adreno).
  - Physical microSD card, USB/OTG serial adapter, Shizuku service, root `chroot` loopback `ext4` quota image.
  - Live `cruor-wm v0.6.6` build/run inside Alpine PRoot (tested headless on host Linux earlier).
  - Full FreeBSD / NetBSD QEMU boot + `provision-bsd.sh`.

## 7. Known Minor Polish / Warnings

- Home card for compressed instances: wide `Decompress` pill slightly truncates `Alpine Linux ...` / `Compress...` at `1080px` width — could shorten or place status on a separate row.
- Non-blocking deprecation warnings: `H264StreamEncoder.kt` (`COLOR_FormatYUV420SemiPlanar`/`Planar`), `StorageManager.kt` (`getExternalFilesDirs`).
- `netbsd_cdn` / `netbsd_ftp` timed out from the previous test network (kept as fallback behind LXC `netbsd` images).
