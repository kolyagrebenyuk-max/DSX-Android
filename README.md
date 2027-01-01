<p align="center">
  <img src="docs/icon.png" width="140" alt="DSX Android Icon" />
</p>

<h1 align="center">DSX Android</h1>

<p align="center">
  <strong>Аналог DualSenseX (DSX) для Android в стиле PlayStation 5</strong><br/>
  Адаптивные курки, RGB-подсветка, HD-вибрация, Bluetooth-динамик (Opus 0x36) и тестер DualSense без Root!
</p>

<p align="center">
  <a href="https://github.com/kolyagrebenyuk-max/DSX-Android/releases/latest">
    <img src="https://img.shields.io/github/v/release/kolyagrebenyuk-max/DSX-Android?style=for-the-badge&color=0070D1&label=Download%20APK" alt="Download Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-12%2B-2EE59D?style=for-the-badge" alt="Android 12+" />
  <img src="https://img.shields.io/badge/Controller-PS5%20DualSense-white?style=for-the-badge" alt="PS5 DualSense" />
</p>

---

## Скачать / Download

Перейдите в раздел **[Releases](https://github.com/kolyagrebenyuk-max/DSX-Android/releases/latest)** и скачайте последний файл `DSX-Android-v*.apk`.

> **Обновление поверх:** Все релизы подписаны одним ключом и используют один пакет (`com.dsx.android`), поэтому новые версии устанавливаются прямо поверх старой через **«Обновить»** без потери ваших профилей.

---

## Возможности / Features

### 1. Динамические игровые профили (NEW: Tomb Raider 2013 Android!)
- Авто-определение запуска **`Tomb Raider (2013)`** (`com.feralinteractive.tombraider_android`) через `DSX Game Engine` (AccessibilityService).
- **Мгновенная перестройка курков L2/R2, RGB и HD-отдачи под оружие Лары по крестовине (D-Pad):**
  - **↑ Лук:** упругое натяжение тетивы на R2 + резкий HD-щелчок срыва при отпускании + янтарный свет.
  - **↓ Пистолет:** металлический 2-ступенчатый спуск + резкий выстрел.
  - **← Дробовик:** тяжёлый упор L2/R2 + мощный двойной HD-удар и эхо помпы.
  - **→ Автомат:** механическая вибрация курка 26 Гц + ритмичная HD-отдача очереди.
- **Живые реакции:** золотая вспышка Инстинкта выживания (`L1`), стальной HD-удар ледоруба (`△`), импульс переката (`○`), живое мерцание пламени **Факела** и парящий **PS5 мини-HUD поверх игры**.

### 2. Адаптивные триггеры L2 / R2 по Bluetooth (`Report 0x31`)
- 7 режимов сопротивления: **Выкл**, **Сопротивление (`0x01`)**, **Оружие / Щелчок (`0x02`)**, **Вибрация / Автомат (`0x06`)**, **PS5 SDK Feedback (`0x21`)**, **PS5 SDK Weapon (`0x25`)**, **PS5 SDK Vibration (`0x26`)**.
- Живой **график кривой усилия** для каждого курка с линией нажатия в реальном времени.
- Работает напрямую через Bluetooth HID (на ряде прошивок, например OriginOS, работает **даже без Shizuku**; для остальных поддерживается **Shizuku**).

### 2. 12 готовых игровых профилей + свои профили
- Шутеры (*Пистолет/DMR*, *Автомат 28 Гц*, *Снайпер*, *Дробовик/Пулемёт*, *Стена 100%*), Гонки (*Газ и Тормоз*, *Дрифт + ABS*), Экшен/RPG (*Лук и Магия*, *Файтинг Hair Trigger*, *Киберпанк Неон*, *PS5 Стандарт*, *Эконом*).
- Сохранение и удаление собственных пользовательских профилей.

### 3. Полноценный тестер PS5 DualSense
- Фотореалистичный PS5 DualSense на главном экране с живой подсветкой всех кнопок (`△ ○ ✕ □`, крестовина, `L1/R1`, `L2/R2`, `Create/Options/PS/Touchpad`), двигающимися стиками (`L3/R3`) и радарами проверки дрифта.

### 4. HD-вибрация и Audio-to-Haptics
- **Прямой HD-движок актуаторов (`0x31`, `valid_flag2 = 0x04`)** — улучшенная эмуляция voice-coil актуаторов DualSense.
- **PS5 3 кГц Волновой HD Haptics (`Report 0x32`, 142 байта)** — реальная 3 кГц стерео-аудиоволна в актуаторах по Bluetooth.
- **HD Audio-to-Haptics (48 кГц DSP)** — перехват звука любой игры/музыки с разделением на суб-бас (левый актуатор) и детектор резких пиков/выстрелов (правый актуатор).
- 8 готовых HD-эффектов (*Микро-клики Taptic*, *Сердцебиение*, *Очередь*, *Снайперка*, *Взрыв*, *Мотор спорткара*, *Дождь*, *Гроза*).

### 5. Динамик, 3.5 мм разъём и Микрофон (Bluetooth `0x36` Opus + USB `0x02`)
- **Настоящий звук на динамик (`0x13`) и 3.5 мм разъём (`0x16`) DualSense по Bluetooth** через встроенный Opus-кодировщик (`48 кГц стерео CBR 160 кбит/с`, Report `0x36`).
- **Трансляция звука телефона / игр → DualSense по Bluetooth** с синхронным 3 кГц HD-вибро.
- **BT MP3/WAV-плеер** (воспроизведение любого трека с телефона на динамик геймпада), **BT-рация** (микрофон телефона → динамик геймпада) и **6 эффектов PS5 Soundboard**.
- Управление оранжевым **диодом кнопки Mute**, источником/усилением микрофона и автоматическая разблокировка **USB-динамика (`USB 0x02`)**.

### 6. Подсветка Lightbar RGB и дизайн в стиле PS5
- Полное управление RGB-панелью, 5 диодами игрока (Player LEDs) и фоновыми анимациями (*Радуга*, *Дыхание*, *По заряду батареи*).
- Интерфейс в стиле **PlayStation 5 Home / Control Center** с анимированным фоном, парящей нижней панелью и адаптивной иконкой.

---

## Требования

- **Android 12+** (API 31+)
- **Sony PlayStation 5 DualSense** (или DualSense Edge)
- **Root не требуется** *(Shizuku опционален — на некоторых прошивках, включая OriginOS, прямой BT HID работает без него)*

---

## Сборка из исходников

```bash
git clone https://github.com/kolyagrebenyuk-max/DSX-Android.git
cd DSX-Android
# Укажите путь к Android SDK в local.properties (JDK 17, Android SDK 35)
gradle assembleDebug
```
