# Terminal & Rish Shell Setup

### What is Rish?
`rish` (Rikka Shizuku Shell) runs privileged terminal commands under `uid=2000(shell)` directly inside Termux or any terminal emulator, without requiring a computer, network cables, or root access.

### Setting Up in Termux
1. On the Home screen of 白い熊 雫, find the card **rish in Termux** and tap **Copy setup command**.
2. Paste the command into Termux and run it. It writes the `rish` script and prints the path it wrote.
3. Verify execution:
   ```sh
   rish -c "id"
   ```
4. The card on the Home screen turns green when the first command has arrived. From then on `rish` runs without asking.

If you regenerate the auth token, the card turns red again: copy and run the setup command once more.

### Interactive Terminal (PTY Support)
白い熊 雫 features a native Pseudo-Terminal (PTY) engine. Running `rish` without arguments launches an interactive shell that supports text editors (`nano`, `micro`, `vim`), pager tools (`less`, `top`), and full ANSI color formatting with terminal window resizing.

### Exclusive Plus Commands
- `plus freeze <package_name>`: Instantly disables an app without deleting data.
- `plus unfreeze <package_name>`: Restores a frozen app.
- `plus appops set <pkg> <op> <mode>`: Manages fine-grained runtime permissions.
