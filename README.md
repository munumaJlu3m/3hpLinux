# 3hpLinux

Android app for running Linux containers (PRoot or root `chroot`) and BSD VMs (QEMU) with a built-in X11/VNC desktop.

Running a Linux desktop on Android usually means installing Termux, a separate X11 app, pasting PRoot flags, and fixing audio and D-Bus by hand. 3hpLinux puts all of that in one APK: pick a distro, tap install, launch.

## Screenshots

| Home | Setup | Immersive XFCE |
|---|---|---|
| <img src="docs/screens/44-home-wrapped-metadata.png" width="240" alt="Home screen"> | <img src="docs/screens/47-setup-vertical-57-distros.png" width="240" alt="Install setup"> | <img src="docs/screens/53-xfce-cutout-edge-to-edge.png" width="240" alt="Immersive XFCE desktop behind display cutout"> |

| Settings & storage | Mirror benchmark | Cold compression |
|---|---|---|
| <img src="docs/screens/45-settings-storage-app-sheet.png" width="240" alt="Settings and app storage breakdown"> | <img src="docs/screens/49-mirrors-speed-benchmark.png" width="240" alt="Mirror speed benchmark"> | <img src="docs/screens/52-distro-info-compressed.png" width="240" alt="Compressed container stats"> |

| Application Finder | Split view | Browser control (WS) |
|---|---|---|
| <img src="docs/screens/43-xfce-immersive-shim-appfinder.png" width="240" alt="XFCE Application Finder and faccessat shim"> | <img src="docs/screens/23-split-view.png" width="240" alt="Split view with two containers"> | <img src="docs/screens/54-remote-cast-ws-rclick.jpg" width="240" alt="Live browser remote right-click on XFCE"> |

More screenshots: [screens.md](screens.md).

## What it does

- Bundles Alpine Linux 3.25 minirootfs inside the APK for offline install.
- Downloads and sets up 57 distros: Alpine (`3.22`–`3.25`), BusyBox, Ubuntu, Debian, Kali, Arch, Fedora, Linux Mint, Rocky, AlmaLinux, CentOS Stream, Oracle Linux, openSUSE, ALT Linux, Void, Gentoo, Devuan, CachyOS, Slackware, Plamo, OpenWrt, FreeBSD (`14.4`–`15.2`), and NetBSD (`11.0`/`11.1`).
- Picks the fastest working mirror automatically by measured download speed across LXC, Alpine, Debian, Arch, FreeBSD, and NetBSD (including guest repo config).
- Lets you pick from 13 browsers (GUI and CLI) and 14 terminal emulators in the vertical setup list.
- Shows total app storage usage with breakdown and cache cleanup in Settings, plus optional compact install (strips docs/caches) and cold Zstd (`.tar.zst`) container compression.
- Runs Linux via PRoot (`seccomp`, `--link2symlink`) without root, or native `chroot` on rooted devices (optional fixed-size `ext4` quota image).
- Runs FreeBSD/NetBSD via QEMU with built-in VNC or serial console.
- Embeds Xlorie (`libXlorie.so`) for X11 desktops (`XFCE`, `LXQt`, `MATE`, `LXDE`, `Openbox`, `i3`) and an optional [`cruor-wm`](https://github.com/munumajlu3m/cruor-wm) Wayland profile.
- Hides Android status and navigation bars and extends behind display cutouts inside a session (edge swipe brings bars back transiently); restores them on Home.
- Routes PulseAudio to Android speakers over a native AAudio bridge.
- Includes `.tar.zst` snapshots, cancelable cloning, export/import, shared Android folders, bidirectional Share intents, local + SFTP file manager, USB-Serial/OTG forwarding, GPU driver profiles (software, Turnip+Zink, VirGL), HiDPI scaling, split-view for two containers, XKB layout switcher, process/port manager, diagnostics doctor, Phantom Process Killer helper (Shizuku/root/ADB), and low-latency browser screen casting & full mouse/touch/keyboard control (H.264/WebCodecs or MJPEG with persistent `/ws-input` WebSocket and Pointer Events).
- UI in English (default), Russian, Spanish, Chinese, and German, with dark and light monochrome themes.

## Build

Requires JDK 17+, Android SDK 35 (`minSdk = 26`, `compileSdk = 35`), NDK `28.2.13676358`, and CMake `3.22.1`.

Set `ANDROID_SDK_ROOT` (or create `local.properties` with `sdk.dir=/path/to/Android/Sdk`), then run:

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Debug APKs are written to `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` and `app/build/outputs/apk/debug/app-x86_64-debug.apk`.

To build signed release APKs (`app-arm64-v8a-release.apk` and `app-x86_64-release.apk`), provide a keystore either via `keystore.properties` in the repo root (gitignored):

```properties
storeFile=/path/to/3hplinux-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

or via environment variables (`THREEP_KEYSTORE_PATH`, `THREEP_KEYSTORE_PASSWORD`, `THREEP_KEY_ALIAS`, `THREEP_KEY_PASSWORD`), then run:

```bash
./gradlew assembleRelease
apksigner verify --print-certs app/build/outputs/apk/release/app-arm64-v8a-release.apk
apksigner verify --print-certs app/build/outputs/apk/release/app-x86_64-release.apk
```

To rebuild `libXlorie.so` and `libproot*.so` from upstream Termux sources:

```bash
./native/build-native.sh
```

Architecture notes, project conventions, and current status: [antigravity.md](antigravity.md).

## License

GPL-3.0. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
