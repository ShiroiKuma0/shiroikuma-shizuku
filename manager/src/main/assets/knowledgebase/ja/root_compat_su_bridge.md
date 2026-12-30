# root 互換性と SU ブリッジ

### 概要
白い熊 雫を使うと、root 専用のアプリを**恒久的な root 化なしで**動かせます。Magisk も KernelSU も、ブートローダーのロック解除も必要ありません。

### ストレージブリッジと SU ブリッジの違い
- **ストレージブリッジ**：許可したアプリが、共有ストレージに高速にアクセスし、インストール済みの APK を読み取れるようにします。ほかのアプリの非公開データ（`/data/data`、`/Android/data`、`/Android/obb`）は初期状態でオフです。NeoBackup などのバックアップアプリで必要な場合は、**開発者向けオプション → アプリデータへの無制限アクセス**をオンにしてください。`su` の代わりには**なりません**。
- **SU ブリッジ**：`/data/local/tmp` に軽量な `su` を作ります。`su -c` を受け取り、Shizuku サーバー（`uid 2000`）で実行します。

### root アプリの設定手順（NeoBackup、AdAway、Swift Backup など）
1. **設定 → root & 互換性 → root互換性ハブ**を開き、**/data/local/tmp にブリッジを配置**をタップします。
2. **すべてセットアップ**をタップします。ターミナルで使う場合は、検索パスの先頭にブリッジを加えます。
   `PATH="/data/local/tmp:$PATH"`
3. 使いたいアプリの設定で、**root アクセス**または **SU のパス**の項目を探します。
4. 実行ファイルのパスとして `/data/local/tmp/su` を貼り付けます。
5. 確認が表示されたら、白い熊 雫でそのアプリを許可します。

### 対応している主なアプリ
- **ファイル管理**：Material Files、Solid Explorer、Cx File Explorer、FV File Explorer、MiXplorer、ZArchiver、Total Commander、X-Plore、Butler。
- **アプリの管理と不要アプリの削除**：App Manager、Canta、Install with Options、Inure、ShizuStore。
- **テーマとシステムの調整**：ColorBlendr、Hex Installer、SystemUI Tuner、LinkSheet、Fabricate Overlay、Root Activity Launcher、Lockscreen Widgets。
- **ネットワーク、音声、セキュリティ**：ShizuWall、RootlessJamesDSP、AdAway、Amarok Hider、Key Mapper、Termux（`rish`）。

### コマンドの扱い
- **実際に実行するもの**：システムプロパティ（`resetprop`、`getprop`、`setprop`）、パッケージ管理（`pm`）、アクティビティ管理（`am`）、app-op、ネットワークのポリシー。
- **成功したように見せるだけのもの**：カーネルモジュールの読み込み（`insmod` / `rmmod`）、パーティションへの直接の書き込み、再起動のコマンド。
- **Google ウォレットと Play Integrity**：白い熊 雫は `su` を隔離しています。ブリッジを使わなくなったときや、厳しい Play Integrity の判定に通す必要があるときは、ハブの **/data/local/tmp からブリッジを削除**をタップしてください。残っている `su` のファイルが削除されます。
