# Root Compatibility & SU Bridge

### Overview
白い熊 雫 enables root-only applications to function **without permanent root access** (no Magisk, KernelSU, or bootloader unlocking required).

### Storage Bridge vs. SU Bridge
- **Storage Bridge**: Gives authorized apps fast file access to shared storage and read-only access to installed APKs. Other apps' private data (`/data/data`, `/Android/data`, `/Android/obb`) is off by default; turn on **Developer options → Unrestricted app data access** for backup tools like NeoBackup. It does **not** simulate an `su` binary.
- **SU Bridge**: Creates a lightweight, standards-compliant `su` executable wrapper in `/data/local/tmp` that intercepts `su -c` and routes execution through the Shizuku server (`uid 2000`).

### Quick Setup for Root Apps (e.g. NeoBackup, AdAway, Swift Backup)
1. Open **Settings → Root & compatibility → Root compatibility hub** and tap **Deploy Bridge to /data/local/tmp**.
2. Tap **Setup All**, or put the bridge first in the search path of a terminal:
   `PATH="/data/local/tmp:$PATH"`
3. In your target app's Settings, find **Root Access** or **Custom SU Binary Path**.
4. Paste `/data/local/tmp/su` as the executable path.
5. Grant the app permission in 白い熊 雫 when prompted.

### Popular Supported Apps
- **File Managers**: Material Files, Solid Explorer, Cx File Explorer, FV File Explorer, MiXplorer, ZArchiver, Total Commander, X-Plore, Butler.
- **Package Management & System Debloat**: App Manager, Canta, Install with Options, Inure, ShizuStore.
- **Theming & System Tweaks**: ColorBlendr, Hex Installer, SystemUI Tuner, LinkSheet, Fabricate Overlay, Root Activity Launcher, Lockscreen Widgets.
- **Network, Audio & Security**: ShizuWall, RootlessJamesDSP, AdAway, Amarok Hider, Key Mapper, Termux (`rish`).

### Command Translation & Sandboxing
- **Real Execution**: System properties (`resetprop`, `getprop`, `setprop`), package management (`pm`), activity management (`am`), app ops, network policies.
- **Ghosted / Mocked Success**: Kernel module loading (`insmod`/`rmmod`), raw block partition writes, system reboot commands.
- **Google Wallet & Play Integrity Protection**: 白い熊 雫 isolates the SU binary. If you disable the bridge or need to pass strict Play Integrity, tap **Remove Bridge from /data/local/tmp** in the hub: it removes the `su` files left there.
