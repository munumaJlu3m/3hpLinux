# 3hpLinux — Скриншоты приложения (v1.4.0)

Все скриншоты сняты вживую на эмуляторе Android 15 (`x86_64`) при проверке подписанного релизного и debug APK.

## 1. Приветствие и главный экран

| Приветствие (English default) | Пустой главный экран (тёмная тема) |
|---|---|
| ![Welcome](docs/screens/01-welcome.png) | ![Empty Home Dark](docs/screens/02-home-empty-dark.png) |

| Главный экран (светлая тема) | Главный экран (тёмная тема) |
|---|---|
| ![Home Light](docs/screens/03-home-light.png) | ![Home Dark](docs/screens/04-home-dark.png) |

| Приостановленная сессия (`Paused`) | Параллельная установка двух XFCE-контейнеров |
|---|---|
| ![Home Paused](docs/screens/05-home-paused.png) | ![Parallel Installs](docs/screens/06-parallel-installs.png) |

## 2. Мастер установки (Linux / Wayland `cruor-wm` / BSD)

| Linux: `cruor-wm (Wayland)`, браузеры, шеллы, GPU и AAudio | BSD (FreeBSD / NetBSD): `GUI (VNC)` / `Console`, RAM и потоки QEMU |
|---|---|
| ![Install cruor-wm](docs/screens/07-install-cruorwm-dark.png) | ![Install BSD](docs/screens/08-install-bsd-light.png) |

## 3. Статистика, снапшоты `.tar.zst`, файлы, SFTP и общие папки

| Статистика и живые графики CPU/RAM/FPS (тёмная) | Снапшоты `.tar.zst` (`Snap 1`, 22 MB → 10 MB) |
|---|---|
| ![Distro Info Dark](docs/screens/09-distro-info-dark.png) | ![Distro Info Snapshot](docs/screens/10-distro-info-snapshot-light.png) |

| Файловый менеджер: `Local` (`/root`, размеры в `B`/`KB`) | Файловый менеджер: вкладка `SFTP` |
|---|---|
| ![Files Local](docs/screens/11-files-local-dark.png) | ![Files SFTP](docs/screens/12-files-sftp-light.png) |

| Менеджер общих папок (SAF + быстрые пресеты) |
|---|
| ![Shared Folders](docs/screens/13-shared-folders.png) |

## 4. Настройки, драйверы GPU, бенчмарк зеркал и USB/OTG

| Настройки: HiDPI, шрифты и разделы v1.2.0 | Настройки: кнопки громкости, AAudio, автопауза, геймпад |
|---|---|
| ![Settings HiDPI](docs/screens/14-settings-hidpi-dark.png) | ![Settings Bindings](docs/screens/15-settings-bindings-light.png) |

| Менеджер драйверов GPU (`EGL14` автодетект `SwiftShader`) | Живой бенчмарк зеркал (мс) |
|---|---|
| ![GPU Drivers](docs/screens/16-gpu-drivers.png) | ![Mirror Benchmark](docs/screens/17-mirror-benchmark.png) |

| USB / OTG, Serial-мост (`3hp-usb-serial`) и статус локального ADB |
|---|
| ![USB OTG](docs/screens/18-usb-otg-serial.png) |

## 5. Рабочее пространство, XFCE, браузерная трансляция и Split-View

| Alpine CLI + `fastfetch` + ряд `FN` (`D1`–`D4`, `F1`–`F5`) | Alpine XFCE внутри `Xlorie` + экранная мышь `VirtualMousePad` |
|---|---|
| ![Alpine CLI FN](docs/screens/19-alpine-cli-fn-row.png) | ![XFCE MousePad](docs/screens/20-xfce-mousepad.png) |

| Вывод экрана в браузер (`LIVE · 0`, Wi-Fi / USB ADB) | Реальный кадр `/frame.jpg`, полученный по `adb forward` |
|---|---|
| ![Remote Cast Sheet](docs/screens/21-remote-cast-live.png) | ![Remote Cast Frame](docs/screens/22-remote-cast-browser-frame.jpg) |

| Dual Container Split-View (два Alpine одновременно) |
|---|
| ![Split View](docs/screens/23-split-view.png) |

## 6. Новое в v1.3.0 (H.264, питание/тепло, процессы/порты, XKB, Доктор, Shizuku)

| Настройки: XKB, питание, порог нагрева (`25.0°C`), Доктор и Shizuku | `DistroInfoSheet` с кнопками `Tasks` и `Doctor` |
|---|---|
| ![Settings v1.3](docs/screens/24-settings-power-thermal-tools.png) | ![Distro Info v1.3](docs/screens/27-distro-info-v13.png) |

| Доктор диагностики (автопроверки и `Auto-Fix`) | Phantom Process Killer (Shizuku / Root / Wireless ADB) |
|---|---|
| ![Diagnostics Doctor](docs/screens/25-diagnostics-doctor.png) | ![Phantom Killer](docs/screens/26-phantom-killer-shizuku.png) |

| Переключатель раскладки `RU` на плавающем баре | Удалённый экран: `H.264 (30 FPS)` / `MJPEG` |
|---|---|
| ![XKB RU](docs/screens/28-xkb-ru-bar.png) | ![Cast H.264](docs/screens/29-remote-cast-h264.png) |

| Task Manager: гостевые процессы (`Nice`, `TERM`, `KILL`) | Task Manager: открытые порты (`4714 AAudio`, `8080 Remote Screen`) |
|---|---|
| ![Task Manager Procs](docs/screens/30-task-manager-processes.png) | ![Task Manager Ports](docs/screens/31-task-manager-ports.png) |

## 7. Исправления и обновления v1.4.0

| Гибкий выбор диска (`1 – N ГБ`, `-`/`+`, `∞`), `cruor-wm v0.6.6`, без дубля памяти | Выбор рабочего стола, браузера, шелла и терминала для FreeBSD / NetBSD |
|---|---|
| ![Setup v1.4](docs/screens/32-setup-v14-slider-cruorwm.png) | ![BSD Setup v1.4](docs/screens/33-setup-v14-bsd-desktop.png) |

| Упрощённый HUD (5 иконок + меню `...` с `Host console (logs)`) | Alpine XFCE: `1x Terminal` (`fastfetch`), `Thunar`, рабочие иконки дока |
|---|---|
| ![HUD Menu v1.4](docs/screens/34-xfce-v14-hud-menu.png) | ![XFCE Terminal Thunar v1.4](docs/screens/35-xfce-v14-terminal-thunar.png) |

| Заполненные меню `Apps` и `Application Finder` (после фикса `faccessat` в Alpine) |
|---|
| ![Apps Menu v1.4](docs/screens/36-xfce-v14-apps-menu.png) |

## 8. Полноэкранный режим (immersive) и аудит v1.4.0

| XFCE в полноэкранном режиме (панели Android скрыты, HUD `...` меню) | Временная строка уведомлений по свайпу сверху + `fastfetch` в `xfce4-terminal` |
|---|---|
| ![Immersive HUD](docs/screens/37-xfce-immersive-hud-menu.png) | ![Transient Bars](docs/screens/38-xfce-immersive-transient-bars.png) |

| Возврат панелей Android на главном экране | Статистика свежей установки Alpine 3.25 · XFCE (`FPS 55`, `1.29 GB`) |
|---|---|
| ![Home Bars Restored](docs/screens/39-home-bars-restored.png) | ![Distro Info Alpine](docs/screens/40-distro-info-alpine-v14.png) |

| Настройка `Fullscreen workspace` (вкл. по умолчанию) | Карточка на главном экране без обрезки метаданных |
|---|---|
| ![Settings Fullscreen](docs/screens/41-settings-fullscreen-workspace.png) | ![Home Metadata](docs/screens/44-home-wrapped-metadata.png) |

| Чистая установка Alpine 3.25 · XFCE: исправленные иконки `Apps` и `Browser` | `lib3hp_faccessat.so`, `LD_PRELOAD` и `Application Finder` с иконкой браузера |
|---|---|
| ![XFCE Apps Fixed](docs/screens/42-xfce-immersive-apps-menu.png) | ![XFCE Shim & AppFinder](docs/screens/43-xfce-immersive-shim-appfinder.png) |

## 9. Обновление v1.4.0 (AppSheet, хранилище, сжатие `.tar.zst`, 57 дистрибутивов, `/ws-input`)

| Настройки `AppSheet` и занятое место (`App storage`, `Clear cache`) | Настройки на русском языке (без смешанных строк) |
|---|---|
| ![Settings Storage](docs/screens/45-settings-storage-app-sheet.png) | ![Settings Russian](docs/screens/46-settings-russian-clean.png) |

| Вертикальный список дистрибутивов (`57` шт., `Show all (57)`) | `13` браузеров, `14` терминалов и `Compact install` |
|---|---|
| ![Setup Vertical 57](docs/screens/47-setup-vertical-57-distros.png) | ![Setup Browsers Terminals](docs/screens/48-setup-browsers-terminals-slim.png) |

| Бенчмарк `20` зеркал по реальной скорости (`MB/s · ms`) | Меню `...` без дублей `Info`/`Stop` (чистый английский) |
|---|---|
| ![Mirrors Speed](docs/screens/49-mirrors-speed-benchmark.png) | ![Home Menu Dedup](docs/screens/50-home-menu-dedup-compress.png) |

| Отменяемое клонирование (`Cloning` + `×`) | Сжатие `.tar.zst` (`1.28 GB → 440 MB`, `-66%`) |
|---|---|
| ![Clone Cancelable](docs/screens/51-home-clone-cancelable.png) | ![Distro Info Compressed](docs/screens/52-distro-info-compressed.png) |

| XFCE за вырезом экрана (`layoutInDisplayCutoutMode=always`, без чёрной полосы) | Контекстное меню XFCE по живому правому клику через `ws://.../ws-input` |
|---|---|
| ![XFCE Cutout Edge](docs/screens/53-xfce-cutout-edge-to-edge.png) | ![Remote WS Right-Click](docs/screens/54-remote-cast-ws-rclick.jpg) |
