# Background Keep-Alive & Battery Optimization

### Keeping 白い熊 雫 Alive
Modern Android manufacturers enforce aggressive background task killers that terminate background services even if battery optimization is turned off.

### Manufacturer-Specific Instructions

#### 1. Samsung Galaxy (One UI 6, 7, 8)
- **Auto Blocker (Knox Rampart)**:
  - Settings → Security and privacy → **Auto Blocker** → Turn **OFF**.
  - One UI 6.1+ Auto Blocker actively terminates background ADB processes and blocks local debugging sockets.
- **Never Sleeping Apps**:
  - Settings → Battery → **Background usage limits** → **Never sleeping apps**.
  - Add **白い熊 雫** to prevent Samsung from placing it in the frozen deep sleep state.

#### 2. Xiaomi / Redmi / POCO (HyperOS & MIUI)
- **Autostart Permission**:
  - Settings → Apps → Manage apps → 白い熊 雫 → Turn **Autostart ON**.
- **Battery Saver**:
  - Set Battery Saver to **No restrictions** (stops the Xiaomi *Millet* daemon from suspending the process).

#### 3. OnePlus / OPPO / Realme (ColorOS / OxygenOS)
- **Background Activity**:
  - App info → Battery usage → Allow **Foreground activity** and **Background activity**.
  - Turn off **Auto-freeze**.

#### 4. Google Pixel & Stock Android
- **App Battery Usage**:
  - Settings → Apps → 白い熊 雫 → App battery usage → Select **Unrestricted** (prevents Android from demoting the app to Standby Bucket 45).

### 白い熊 雫 Device Hardening
Under **Settings → Startup & behavior**, turn on **Device hardening & keepalive** to let 白い熊 雫 maintain its own battery exemptions and reset restrictive app-op flags with shell privileges each time the server starts. It is off by default.
