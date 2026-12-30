# Security, Privacy & Sandboxing Architecture

### Security Philosophy
Traditional rooting tools (Magisk, KernelSU, APatch) grant Ring-0 / `uid=0` privileges that bypass all Linux Discretionary Access Controls (DAC) and Android SELinux rules. This introduces critical security risks: rogue apps can silently read private credentials, compromise banking tokens, or cause permanent bootloops.

### The Shizuku Privilege Model (`uid 2000`)
白い熊 雫 strictly operates within Android's `android.uid.shell` (UID 2000) security context:
- **Enforced Sandbox**: Cannot tamper with the Linux kernel, boot partitions, or cryptographic hardware keystores.
- **Google Wallet & Banking Safety**: Because system integrity remains untouched, Play Integrity (DEVICE / BASIC integrity) and Samsung Knox remain un-tripped.
- **Binder IPC Security**: Client applications cannot execute unauthorized actions; every request is verified via Binder calling UID token checks.

### What an Allowed App Can Do
- An app you allow gets Shizuku's shell access (`uid 2000`, or root in root mode). Only allow apps you trust.
- **Riskier Plus APIs are off for other apps by default**: other apps' private data, and personal data and device control (SMS, contacts, call log, location, clipboard, notifications, screenshots, input injection, reboot). Turn them on in **Developer options → Unrestricted access (risky)** (unlock Developer options by tapping the version 7 times in Settings → About). They apply to every allowed app and stop the moment you turn them off.
- **Per-app API scopes** (in an app's details under Authorized apps) limit one app further. Turning off any scope also blocks shell commands for that app: it can't run commands, open an interactive shell or start its own background services through 白い熊 雫. Your choices are kept when 白い熊 雫 restarts.
- **Quick safety check** (optional, Settings → App safety check): the access request shows where the app came from, when it was installed and its signer. VirusTotal and Pithus look-ups are switched off in this app: nothing about your apps is sent anywhere.

### Backups & Network Use
- Backups never include your ADB key or which apps you allowed. API keys, trusted Wi-Fi names and hidden apps are only in the encrypted export. After a restore, 白い熊 雫 tells you what didn't come back.
- There is no crash reporting, no analytics and no tracker. A crash report stays on this device unless you share it yourself.
- The app sends one request of its own, and only when you tap **Check for update**: it reads the list of its releases on GitHub and sends nothing about your device.

### Full Auditing & Transparency
- **Live Activity Log**: 白い熊 雫 maintains an audit log of every Binder request, transaction type, calling application, and timestamp.
- **One-Tap Kill Switch**: Tapping **Stop** immediately halts the Shizuku server and disconnects all authorized clients.
- **Granular Permissions**: You can revoke access from any authorized app at any time without restarting the phone.
