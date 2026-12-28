# 3hpLinux

Android app for running Linux containers (PRoot or root `chroot`) and BSD VMs (QEMU) with a built-in X11/VNC desktop.

Running a Linux desktop on Android usually means installing Termux, a separate X11 app, pasting PRoot flags, and fixing audio and D-Bus by hand. 3hpLinux puts all of that in one APK: pick a distro, tap install, launch.

## Screenshots

| Home | Setup | Immersive XFCE |
|---|---|---|
| <img src="docs/screens/44-home-wrapped-metadata.png" width="240" alt="Home screen"> | <img src="docs/screens/32-setup-v14-slider-cruorwm.png" width="240" alt="Install setup"> | <img src="docs/screens/42-xfce-immersive-apps-menu.png" width="240" alt="Immersive XFCE desktop and Apps menu"> |

| Terminal & transient bar | Application Finder | Split view |
|---|---|---|
| <img src="docs/screens/38-xfce-immersive-transient-bars.png" width="240" alt="Terminal with fastfetch and transient status bar"> | <img src="docs/screens/43-xfce-immersive-shim-appfinder.png" width="240" alt="XFCE Application Finder and faccessat shim"> | <img src="docs/screens/23-split-view.png" width="240" alt="Split view with two containers"> |

| Distro stats | Task manager | Remote screen |
|---|---|---|
| <img src="docs/screens/40-distro-info-alpine-v14.png" width="240" alt="Distro stats and graphs"> | <img src="docs/screens/30-task-manager-processes.png" width="240" alt="Guest process manager"> | <img src="docs/screens/29-remote-cast-h264.png" width="240" alt="Remote screen streaming sheet"> |

More screenshots: [screens.md](screens.md).

## What it does

- Bundles Alpine Linux 3.25 minirootfs inside the APK for offline install.
- Downloads and sets up Ubuntu, Debian, Kali, Arch, Fedora, Linux Mint, Rocky, AlmaLinux, CentOS Stream, Oracle Linux, openSUSE, Void, Gentoo, Devuan, CachyOS, Slackware, OpenWrt, FreeBSD (`15.2`/`14.5`), and NetBSD (`11.1`).
- Runs Linux via PRoot (`seccomp`, `--link2symlink`) without root, or native `chroot` on rooted devices (optional fixed-size `ext4` quota image).
- Runs FreeBSD/NetBSD via QEMU with built-in VNC or serial console.
- Embeds Xlorie (`libXlorie.so`) for X11 desktops (`XFCE`, `LXQt`, `MATE`, `LXDE`, `Openbox`, `i3`) and an optional [`cruor-wm`](https://github.com/munumajlu3m/cruor-wm) Wayland profile.
- Hides Android status and navigation bars inside a session (edge swipe brings them back transiently) and restores them on Home.
- Routes PulseAudio to Android speakers over a native AAudio bridge.
- Includes `.tar.zst` snapshots, clone/export/import, shared Android folders, bidirectional Share intents, local + SFTP file manager, USB-Serial/OTG forwarding, GPU driver profiles (software, Turnip+Zink, VirGL), HiDPI scaling, split-view for two containers, XKB layout switcher, process/port manager, diagnostics doctor, Phantom Process Killer helper (Shizuku/root/ADB), and browser screen casting (H.264/WebCodecs with MJPEG fallback).
- UI in English (default), Russian, Spanish, Chinese, and German, with dark and light monochrome themes.

## Build

Requires JDK 17+, Android SDK 35 (`minSdk = 26`, `compileSdk = 35`), NDK `28.2.13676358`, and CMake `3.22.1`.

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

To rebuild `libXlorie.so` and `libproot.so`:

```bash
./native/build-native.sh
```

## License

GPL-3.0. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
