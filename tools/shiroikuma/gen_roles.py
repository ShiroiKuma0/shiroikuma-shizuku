#!/usr/bin/env python3
"""Fork: generates the colour ROLE table of 白い熊 雫 from the one table below.

Run from the repository root:  python3 tools/shiroikuma/gen_roles.py

Writes
  manager/src/main/java/af/shizuku/manager/shiroikuma/chrome/SkRoleTable.kt   the enums and the defaults
  manager/src/main/res/values/sk_roles.xml             one colour resource per role (its computed default)
  manager/src/main/res/values/sk_theme.xml             the overlay and the dialog theme, naming roles only
  manager/src/main/res/values/strings_sk_roles.xml     section and role labels, English
  manager/src/main/res/values-ja/strings_sk_roles.xml  the same keys, Japanese

A role's default is one of
  "#AARRGGBB"            a literal (only the two primaries and the colours that carry meaning)
  ("=", ROLE)            another role
  ("=", ROLE, alpha)     another role at that alpha
  ("mix", fraction)      that far from BACKGROUND to ACCENT, opaque

A role line is  NAME, preference key, section, English label, Japanese label, default.
The foundation roles keep the keys of the older colour knobs (color_background, color_accent, …),
so a colour 白い熊 set before the roles existed keeps its meaning.
"""
import os

SECTIONS = [  # key, English, Japanese — "eximport" and "maintenance" hold no role
    ("eximport", "Export / Import", "エクスポート / インポート"),
    ("foundation", "Foundation", "基本"),
    ("text", "Text and icons", "文字とアイコン"),
    ("buttons", "Buttons", "ボタン"),
    ("dialogs", "Dialogs", "ダイアログ"),
    ("switches", "Switches", "スイッチ"),
    ("marks", "Check boxes and radio buttons", "チェックボックスとラジオボタン"),
    ("menus", "Menus", "メニュー"),
    ("lists", "Lists", "一覧"),
    ("fields", "Text fields", "入力欄"),
    ("filters", "Filters", "絞り込み"),
    ("files", "File dialog", "ファイルダイアログ"),
    ("share", "Share dialog", "共有ダイアログ"),
    ("bars", "Bars", "バー"),
    ("home", "Home cards", "ホームのカード"),
    ("status", "Server status card", "サーバー状態カード"),
    ("apps", "Apps list", "アプリ一覧"),
    ("hub", "System Hub", "システムハブ"),
    ("settings", "Settings screens", "設定画面"),
    ("sheets", "Sheets and snackbars", "シートとスナックバー"),
    ("toasts", "Toasts", "トースト"),
    ("widget", "Widget and notifications", "ウィジェットと通知"),
    ("scheme", "Screens: shared colours", "画面に共通の色"),
    ("page", "This page", "このページ"),
    ("maintenance", "Maintenance", "保守"),
]

# The two primaries. Written here once; nothing else in the app spells them.
Y, K = "#FFFFFF00", "#FF000000"
CLEAR = "#00000000"
R = lambda role, a=None: ("=", role) if a is None else ("=", role, a)
FAB_EN, FAB_JA = "Floating button", "フローティングボタン"
NAV_EN, NAV_JA = "Floating navigation bar", "フローティングナビゲーションバー"
SEC_EN, SEC_JA = "Section icon", "セクションのアイコン"

ROLES = [
    ("BACKGROUND", "color_background", "foundation", "Background", "背景", K),
    ("ACCENT", "color_accent", "foundation", "Accent", "強調色", Y),
    ("TEXT", "color_text", "foundation", "Text", "文字", R("ACCENT")),
    ("NOTE", "color_text_dim", "foundation", "Explanations (dim gold)", "説明文（くすんだ金色）", ("mix", 0.785)),
    ("SURFACE", "color_surface", "foundation", "Surfaces", "表面", R("BACKGROUND")),
    ("OUTLINE", "color_border", "foundation", "Border, major", "枠線（主）", R("ACCENT")),
    ("OUTLINE_VARIANT", "color_border_minor", "foundation", "Border, minor", "枠線（副）", "#FF4A4A4A"),
    ("ERROR", "color_warn", "foundation", "Warnings and errors", "警告とエラー", "#FFFF0000"),

    ("TEXT_SECONDARY", "sk_text_secondary", "text", "Secondary text", "補助の文字", R("NOTE")),
    ("TEXT_HINT", "sk_text_hint", "text", "Hints", "ヒント", ("mix", 0.55)),
    ("TEXT_DISABLED", "sk_text_disabled", "text", "Disabled text", "無効な文字", R("TEXT", 0.38)),
    ("HEADING", "color_heading", "text", "Headings", "見出し", R("ACCENT")),
    ("LINK", "sk_link", "text", "Links", "リンク", R("ACCENT")),
    ("TEXT_SELECTION", "sk_text_selection", "text", "Text selection", "文字の選択範囲", R("ACCENT", 0.35)),
    ("ICON", "color_icon", "text", "Icons", "アイコン", R("ACCENT")),
    ("ICON_ACTIVE", "sk_icon_active", "text", "Icons, active", "アイコン（有効時）", R("ACCENT")),
    ("ON_ACCENT", "sk_on_accent", "text", "Text on an accent ground", "強調色の上の文字", R("BACKGROUND")),

    ("PILL_FRAME", "sk_pill_frame", "buttons", "Frame", "枠", R("ACCENT")),
    ("PILL_TEXT", "sk_pill_text", "buttons", "Label", "ラベル", R("ACCENT")),
    ("PILL_GROUND", "sk_pill_ground", "buttons", "Ground", "地", CLEAR),
    ("DELETE", "sk_delete", "buttons", "Buttons that delete", "削除するボタン", "#FFFF0000"),
    ("FAB_FRAME", "sk_fab_frame", "buttons", FAB_EN + ", ring", FAB_JA + "の輪", R("ACCENT")),
    ("FAB_ICON", "sk_fab_icon", "buttons", FAB_EN + ", icon", FAB_JA + "のアイコン", R("ACCENT")),
    ("FAB_GROUND", "sk_fab_ground", "buttons", FAB_EN + ", ground", FAB_JA + "の地", R("BACKGROUND")),

    ("DIALOG_GROUND", "sk_dialog_ground", "dialogs", "Background", "背景", R("BACKGROUND")),
    ("DIALOG_FRAME", "sk_dialog_frame", "dialogs", "Frame", "枠", R("ACCENT")),
    ("DIALOG_TITLE", "sk_dialog_title", "dialogs", "Title", "タイトル", R("TEXT")),
    ("DIALOG_TEXT", "sk_dialog_text", "dialogs", "Text", "本文", R("TEXT")),
    ("DIALOG_BUTTON_TEXT", "sk_dialog_button_text", "dialogs", "Button label", "ボタンのラベル", R("PILL_TEXT")),
    ("DIALOG_BUTTON_FRAME", "sk_dialog_button_frame", "dialogs", "Button frame", "ボタンの枠", R("PILL_FRAME")),
    ("DIALOG_MARK", "sk_dialog_mark", "dialogs", "Check boxes and radio buttons", "チェックボックスとラジオボタン", R("MARK_ON")),
    ("DIALOG_DELETE", "sk_dialog_delete", "dialogs", "Buttons that delete", "削除するボタン", R("DELETE")),

    ("SWITCH_ON", "sk_switch_on", "switches", "On", "オン", R("ACCENT")),
    ("SWITCH_OFF", "sk_switch_off", "switches", "Off", "オフ", ("mix", 0.55)),

    ("MARK_ON", "sk_mark_on", "marks", "Chosen", "選択済み", R("ACCENT")),
    ("MARK_OFF", "sk_mark_off", "marks", "Not chosen", "未選択", ("mix", 0.55)),

    ("MENU_GROUND", "sk_menu_ground", "menus", "Background", "背景", R("BACKGROUND")),
    ("MENU_FRAME", "sk_menu_frame", "menus", "Frame", "枠", R("ACCENT")),
    ("MENU_LABEL", "sk_menu_label", "menus", "Label", "ラベル", R("TEXT")),
    ("MENU_ROW_FRAME", "sk_menu_row_frame", "menus", "Row frame", "行の枠", R("ACCENT")),
    ("MENU_DIVIDER", "sk_menu_divider", "menus", "Divider", "区切り線", ("mix", 0.7)),
    # the menu icon roles, with the defaults of 2026-11-23
    ("ICON_CONNECT", "sk_icon_connect", "menus", "Icon: start, connect, restart", "アイコン：開始・接続・再起動", "#FF00A550"),
    ("ICON_MESSAGE", "sk_icon_message", "menus", "Icon: write, edit", "アイコン：書く・編集", "#FF0066FF"),
    ("ICON_CONTACT", "sk_icon_contact", "menus", "Icon: apps and people", "アイコン：アプリ・人", "#FF00B0FF"),
    ("ICON_SHARE", "sk_icon_share", "menus", "Icon: copy, share, export", "アイコン：コピー・共有・エクスポート", "#FFFF8000"),
    ("ICON_VIEW", "sk_icon_view", "menus", "Icon: view, open, settings", "アイコン：表示・開く・設定", R("ACCENT")),
    ("ICON_BLOCK", "sk_icon_block", "menus", "Icon: stop, block, lock", "アイコン：停止・拒否・ロック", "#FFFF3D7F"),
    ("ICON_DELETE", "sk_icon_delete", "menus", "Icon: delete, remove", "アイコン：削除", R("DELETE")),

    ("LIST_DIVIDER", "color_divider", "lists", "Divider", "区切り線", ("mix", 0.7)),
    ("LIST_PRESSED", "sk_list_pressed", "lists", "Pressed row", "押した行", R("ACCENT", 0.3)),
    ("LIST_SELECTED", "sk_list_selected", "lists", "Selected row", "選択した行", ("mix", 0.2)),
    ("LIST_SELECTED_TEXT", "sk_list_selected_text", "lists", "Selected row, text", "選択した行の文字", R("TEXT")),
    ("CARD_GROUND", "card_fill", "lists", "Card ground", "カードの地", R("SURFACE")),
    ("CARD_FRAME", "sk_card_frame", "lists", "Card frame, major", "カードの枠（主）", R("OUTLINE")),
    ("CARD_FRAME_MINOR", "sk_card_frame_minor", "lists", "Card frame, minor", "カードの枠（副）", R("OUTLINE_VARIANT")),

    ("FIELD_TEXT", "sk_field_text", "fields", "Text", "文字", R("TEXT")),
    ("FIELD_HINT", "sk_field_hint", "fields", "Hint", "ヒント", R("TEXT_HINT")),
    ("FIELD_FRAME", "sk_field_frame", "fields", "Frame and underline", "枠と下線", R("ACCENT")),

    # the filter head above every list that is narrowed (shiroikuma/filters/)
    ("FILTER_FIELD_FRAME", "sk_filter_field_frame", "filters", "Search field, frame", "検索欄の枠", R("FIELD_FRAME")),
    ("FILTER_FIELD_TEXT", "sk_filter_field_text", "filters", "Search field, text", "検索欄の文字", R("FIELD_TEXT")),
    ("FILTER_FIELD_HINT", "sk_filter_field_hint", "filters", "Search field, hint", "検索欄のヒント", R("NOTE")),
    ("FILTER_COUNT_FOUND", "sk_filter_count_found", "filters", "Count, found", "件数（該当）", R("ACCENT")),
    ("FILTER_COUNT_TOTAL", "sk_filter_count_total", "filters", "Count, total", "件数（全体）", R("NOTE")),
    ("FILTER_BASE", "sk_filter_base", "filters", "“All”, sorting and 族", "「すべて」・並べ替え・族", R("SECTION_BASE")),
    ("FILTER_GREEN", "sk_filter_green", "filters", "States: allowed, started, user", "状態：許可・開始・ユーザー", R("SECTION_CONTROLS")),
    ("FILTER_SKY", "sk_filter_sky", "filters", "States: default, connection, frozen", "状態：既定・接続・凍結", R("SECTION_WORDS")),
    ("FILTER_BLUE", "sk_filter_blue", "filters", "States: hidden, system, app events", "状態：非表示・システム・アプリのイベント", R("SECTION_FRAME")),
    ("FILTER_ORANGE", "sk_filter_orange", "filters", "States: permission, configured", "状態：権限・設定済み", R("SECTION_REACH")),
    ("FILTER_RED", "sk_filter_red", "filters", "States: denied, blocked, stopped", "状態：拒否・ブロック・停止", R("SECTION_WARNING")),
    ("FILTER_ROSE", "sk_filter_rose", "filters", "States: watchdog and system events", "状態：ウォッチドッグ・システムのイベント", R("SECTION_FLASH")),
    ("FILTER_BADGE_GROUND", "sk_filter_badge_ground", "filters", "Badge, ground", "バッジの地", R("ACCENT")),
    ("FILTER_BADGE_TEXT", "sk_filter_badge_text", "filters", "Badge, number", "バッジの数字", R("ON_ACCENT")),
    ("FILTER_PANEL_FRAME", "sk_filter_panel_frame", "filters", "Unfolded panel, frame", "開いた枠の線", R("OUTLINE")),
    ("FILTER_PANEL_GROUND", "sk_filter_panel_ground", "filters", "Unfolded panel, ground", "開いた枠の地", R("BACKGROUND")),
    ("FILTER_HELP", "sk_filter_help", "filters", "Help line", "説明の行", R("NOTE")),
    ("FILTER_DROP", "sk_filter_drop", "filters", "Drop mark while dragging", "ドラッグ中の目印", R("ACCENT")),

    # the file dialog (shiroikuma/files/)
    ("FILE_SURROUND", "sk_file_surround", "files", "The app around it", "周りのアプリ", R("BACKGROUND", 0.7)),
    ("FILE_SAVE", "sk_file_save", "files", "Saving: icon", "保存：アイコン", R("SECTION_REACH")),
    ("FILE_OPEN", "sk_file_open", "files", "Opening a file: icon", "ファイルを開く：アイコン", R("SECTION_WORDS")),
    ("FILE_DIRECTORY", "sk_file_directory", "files", "Directory: icon", "ディレクトリ：アイコン", R("SECTION_FRAME")),
    ("FILE_NAME", "sk_file_name", "files", "File name: icon", "ファイル名：アイコン", R("SECTION_WORDS")),
    ("FILE_BOX_FRAME", "sk_file_box_frame", "files", "Path and list: frame", "場所と一覧：枠", ("mix", 0.7)),
    ("FILE_MARK", "sk_file_mark", "files", "Marked file: frame", "選んだファイル：枠", R("ACCENT")),
    ("FILE_BACK", "sk_file_back", "files", "Files that cannot be taken", "選べないファイル", ("mix", 0.55)),
    ("FILE_TOOL", "sk_file_tool", "files", "Tools of the list: search, order, look, hidden files", "一覧のツール：検索、並び順、表示形式、隠しファイル", R("ACCENT")),
    ("FILE_ROW_LINE", "sk_file_row_line", "files", "Line between two entries of the list", "一覧の項目の間の線", ("mix", 0.3)),
    ("FILE_GRIP", "sk_file_grip", "files", "Scroll grip at the edge of a long list", "長い一覧の端のスクロールのつまみ", R("ACCENT")),
    ("SEARCH_NAME", "sk_search_name", "files", "Search: by name", "検索：名前", R("SECTION_FLASH")),
    ("SEARCH_TAGS", "sk_search_tags", "files", "Search: tags", "検索：タグ", R("SECTION_WORDS")),
    ("SEARCH_REGEX", "sk_search_regex", "files", "Search: regular expression", "検索：正規表現", R("SECTION_REACH")),
    ("SEARCH_HOW", "sk_search_how", "files", "Search: how to search", "検索：使い方", R("SECTION_FRAME")),
    ("FOUND_KINDS", "sk_found_kinds", "files", "Search: heading of the kinds", "検索：種類の見出し", R("SECTION_FRAME")),
    ("FOUND_CODES", "sk_found_codes", "files", "Search: codes", "検索：コード", R("ACCENT")),
    ("FOUND_YEARS", "sk_found_years", "files", "Search: years", "検索：年", R("SECTION_REACH")),
    ("FOUND_DIRECTORIES", "sk_found_directories", "files", "Found: directories", "検索結果：ディレクトリ", "#FFFFFFFF"),
    ("FOUND_PICTURES", "sk_found_pictures", "files", "Found: pictures", "検索結果：画像", R("SECTION_WORDS")),
    ("FOUND_VIDEOS", "sk_found_videos", "files", "Found: videos", "検索結果：動画", R("SECTION_FLASH")),
    ("FOUND_AUDIO", "sk_found_audio", "files", "Found: audio", "検索結果：音声", R("SECTION_REACH")),
    ("FOUND_DOCUMENTS", "sk_found_documents", "files", "Found: documents", "検索結果：文書", R("ACCENT")),
    ("FOUND_ARCHIVES", "sk_found_archives", "files", "Found: archives", "検索結果：アーカイブ", ("mix", 0.55)),
    ("FOUND_APPS", "sk_found_apps", "files", "Found: apps", "検索結果：アプリ", R("SECTION_WARNING")),
    ("FOUND_OTHER", "sk_found_other", "files", "Found: other", "検索結果：その他", "#FF9E9E9E"),

    # the share dialog (shiroikuma/share/); its pills are the menu's, its panel the dialogs'
    ("SHARE_COUNT", "sk_share_count", "share", "Floating count", "浮かぶ件数", "#FFC8C800"),
    ("SHARE_COUNT_GROUND", "sk_share_count_ground", "share", "Floating count, ground", "浮かぶ件数の地", R("DIALOG_GROUND")),
    ("SHARE_GRIP", "sk_share_grip", "share", "Scroll grip", "スクロールのつまみ", R("ACCENT")),
    ("SHARE_LINE", "sk_share_line", "share", "Scroll line", "スクロールの線", R("LIST_DIVIDER")),

    ("TOOLBAR_GROUND", "sk_toolbar_ground", "bars", "Top bar, ground", "上部バーの地", R("BACKGROUND")),
    ("TOOLBAR_TITLE", "sk_toolbar_title", "bars", "Top bar, title", "上部バーのタイトル", R("TEXT")),
    ("TOOLBAR_ICON", "sk_toolbar_icon", "bars", "Top bar, icons", "上部バーのアイコン", R("ACCENT")),
    ("NAVIGATION_BAR", "sk_navigation_bar", "bars", NAV_EN + ", ground", NAV_JA + "の地", R("BACKGROUND")),
    ("BOTTOM_NAV_ACTIVE", "sk_bottom_nav_active", "bars", NAV_EN + ", active item", NAV_JA + "の選択中の項目", R("ACCENT")),

    ("HOME_CARD_GROUND", "sk_home_card_ground", "home", "Ground", "地", R("CARD_GROUND")),
    ("HOME_CARD_FRAME", "sk_home_card_frame", "home", "Frame", "枠", R("CARD_FRAME")),
    ("HOME_CARD_TITLE", "sk_home_card_title", "home", "Title", "タイトル", R("TEXT")),
    ("HOME_CARD_TEXT", "sk_home_card_text", "home", "Text", "本文", R("TEXT")),
    ("HOME_CARD_ICON", "sk_home_card_icon", "home", "Icons", "アイコン", R("ICON")),

    ("STATUS_RUNNING", "sk_status_running", "status", "Outline, running", "枠（動作中）", R("ACCENT")),
    ("STATUS_STOPPED", "sk_status_stopped", "status", "Outline, stopped", "枠（停止中）", R("ERROR")),
    ("STATUS_OK", "sk_status_ok", "status", "Status colour, running", "状態の色（動作中）", "#FF00A550"),
    ("STATUS_FAILED", "sk_status_failed", "status", "Status colour, stopped", "状態の色（停止中）", "#FFFF0000"),

    ("APPS_NAME", "sk_apps_name", "apps", "App name", "アプリ名", R("TEXT")),
    ("APPS_PACKAGE", "sk_apps_package", "apps", "Package name", "パッケージ名", R("NOTE")),
    ("APPS_TAG", "sk_apps_tag", "apps", "App kind label", "アプリの種類の表示", "#FF00B0FF"),
    ("APPS_AWARE", "sk_apps_aware", "apps", "Shizuku support label", "Shizuku 対応の表示", R("ACCENT")),
    ("APPS_WARNING", "sk_apps_warning", "apps", "Requirement warnings", "必要条件の警告", R("ERROR")),

    ("HUB_CARD_FRAME", "sk_hub_card_frame", "hub", "Card frame", "カードの枠", R("CARD_FRAME")),
    ("HUB_TILE_FRAME", "sk_hub_tile_frame", "hub", "Tile and row frame", "タイルと行の枠", R("CARD_FRAME_MINOR")),

    ("SETTINGS_TITLE", "sk_settings_title", "settings", "Titles", "項目名", R("TEXT")),
    ("SETTINGS_SUMMARY", "sk_settings_summary", "settings", "Explanations", "説明文", R("NOTE")),
    ("SETTINGS_ICON", "sk_settings_icon", "settings", "Icons without a role", "役割のないアイコン", R("ICON")),
    ("SETTINGS_SLIDER", "sk_settings_slider", "settings", "Sliders", "スライダー", R("ACCENT")),
    ("SETTINGS_HEADER", "sk_settings_header", "settings", "Group headings", "グループの見出し", R("HEADING")),
    ("SETTINGS_GROUP_GROUND", "sk_settings_group_ground", "settings", "Group ground", "グループの地", R("CARD_GROUND")),
    ("SETTINGS_GROUP_FRAME", "sk_settings_group_frame", "settings", "Group frame", "グループの枠", R("CARD_FRAME")),

    ("SHEET_GROUND", "sk_sheet_ground", "sheets", "Sheet, ground", "シートの地", R("BACKGROUND")),
    ("SHEET_FRAME", "sk_sheet_frame", "sheets", "Sheet, frame", "シートの枠", R("ACCENT")),
    ("SNACK_GROUND", "sk_snack_ground", "sheets", "Snackbar, ground", "スナックバーの地", R("BACKGROUND")),
    ("SNACK_TEXT", "sk_snack_text", "sheets", "Snackbar, text", "スナックバーの文字", R("TEXT")),
    ("SNACK_FRAME", "sk_snack_frame", "sheets", "Snackbar, frame", "スナックバーの枠", R("OUTLINE")),
    ("SNACK_ACTION", "sk_snack_action", "sheets", "Snackbar, action", "スナックバーの操作", R("ACCENT")),

    ("TOAST_GROUND", "sk_toast_ground", "toasts", "Ground", "地", R("BACKGROUND")),
    ("TOAST_TEXT", "sk_toast_text", "toasts", "Text", "文字", R("TEXT")),
    ("TOAST_FRAME", "sk_toast_frame", "toasts", "Frame", "枠", R("ACCENT")),

    ("WIDGET_GROUND", "sk_widget_ground", "widget", "Widget, ground", "ウィジェットの地", R("BACKGROUND")),
    ("WIDGET_TITLE", "sk_widget_title", "widget", "Widget, title", "ウィジェットのタイトル", R("TEXT")),
    ("WIDGET_TEXT", "sk_widget_text", "widget", "Widget, status line", "ウィジェットの状態表示", R("NOTE")),
    ("WIDGET_ICON", "sk_widget_icon", "widget", "Widget, icons", "ウィジェットのアイコン", R("ACCENT")),
    ("WIDGET_ICON_GROUND", "sk_widget_icon_ground", "widget", "Widget, icon ground", "ウィジェットのアイコンの地", R("BACKGROUND")),
    ("NOTIFICATION", "sk_notification", "widget", "Notification accent", "通知の強調色", R("ACCENT")),

    # the seven section-icon colours, each with one meaning (the skill's defaults)
    ("SECTION_BASE", "sk_section_base", "page", SEC_EN + ": the base and its settings", SEC_JA + "：基本と設定", R("ACCENT")),
    ("SECTION_CONTROLS", "sk_section_controls", "page", SEC_EN + ": controls", SEC_JA + "：操作するもの", "#FF00A550"),
    ("SECTION_WORDS", "sk_section_words", "page", SEC_EN + ": words", SEC_JA + "：文字", "#FF00B0FF"),
    ("SECTION_FRAME", "sk_section_frame", "page", SEC_EN + ": the frame and its boxes", SEC_JA + "：枠と区画", "#FF0066FF"),
    ("SECTION_REACH", "sk_section_reach", "page", SEC_EN + ": reaching out", SEC_JA + "：やり取り", "#FFFF8000"),
    ("SECTION_WARNING", "sk_section_warning", "page", SEC_EN + ": warning", SEC_JA + "：警告", "#FFFF0000"),
    ("SECTION_FLASH", "sk_section_flash", "page", SEC_EN + ": a brief flash", SEC_JA + "：一瞬の表示", "#FFFF3D7F"),
]

# The Material colour scheme: every entry a role of its own. The Compose ColorScheme is built
# from these (ShiroikumaTheme) and the overlay points Material's attribute of the same entry at
# the same role, so the View half and the Compose half cannot drift apart.
#   entry (the ColorScheme property), theme attribute or None, English, Japanese, default
# Defaults keep two rules of this theme: every container is FLAT (the background, never an accent
# at low alpha — yellow over black composites to olive), and the surface tint is clear.
FAMILIES = [("primary", "Primary", "主色"), ("secondary", "Secondary", "第二色"), ("tertiary", "Tertiary", "第三色")]
SCHEME = []
for f, en, ja in FAMILIES:
    F = f[0].upper() + f[1:]
    SCHEME += [
        (f, "color" + F, en, ja, R("ACCENT")),
        ("on" + F, "colorOn" + F, "On " + en.lower(), ja + "の上の文字", R("ON_ACCENT")),
        (f + "Container", "color%sContainer" % F, en + " container", ja + "の区画", R("BACKGROUND")),
        ("on%sContainer" % F, "colorOn%sContainer" % F, "On " + en.lower() + " container", ja + "の区画の上の文字", R("ACCENT")),
        (f + "Fixed", "color%sFixed" % F, en + ", fixed", ja + "（固定）", R("BACKGROUND")),
        (f + "FixedDim", "color%sFixedDim" % F, en + ", fixed and dim", ja + "（固定・暗め）", R("BACKGROUND")),
        ("on%sFixed" % F, "colorOn%sFixed" % F, "On " + en.lower() + ", fixed", ja + "（固定）の上の文字", R("ACCENT")),
        ("on%sFixedVariant" % F, "colorOn%sFixedVariant" % F, "On " + en.lower() + ", fixed, quiet", ja + "（固定）の上の控えめな文字", R("NOTE")),
    ]
SCHEME += [
    ("inversePrimary", "colorPrimaryInverse", "Primary, inverse", "主色（反転）", R("ACCENT")),
    ("background", "android:colorBackground", "Screen background", "画面の背景", R("BACKGROUND")),
    ("onBackground", "colorOnBackground", "On screen background", "画面の背景の上の文字", R("TEXT")),
    ("surface", "colorSurface", "Surface", "表面", R("CARD_GROUND")),
    ("onSurface", "colorOnSurface", "On surface", "表面の上の文字", R("TEXT")),
    ("surfaceVariant", "colorSurfaceVariant", "Surface, variant", "表面（別種）", R("CARD_GROUND")),
    ("onSurfaceVariant", "colorOnSurfaceVariant", "On surface, quiet", "表面の上の控えめな文字", R("TEXT_SECONDARY")),
    ("surfaceTint", "elevationOverlayAccentColor", "Surface tint of raised surfaces", "浮いた表面の色かぶり", CLEAR),
    ("inverseSurface", "colorSurfaceInverse", "Surface, inverse", "表面（反転）", R("TEXT")),
    ("inverseOnSurface", "colorOnSurfaceInverse", "On inverse surface", "反転した表面の上の文字", R("BACKGROUND")),
    ("surfaceBright", "colorSurfaceBright", "Surface, bright", "表面（明るめ）", R("CARD_GROUND")),
    ("surfaceDim", "colorSurfaceDim", "Surface, dim", "表面（暗め）", R("BACKGROUND")),
    ("surfaceContainerLowest", "colorSurfaceContainerLowest", "Container, lowest", "区画（最も低い）", R("BACKGROUND")),
    ("surfaceContainerLow", "colorSurfaceContainerLow", "Container, low", "区画（低い）", R("BACKGROUND")),
    ("surfaceContainer", "colorSurfaceContainer", "Container", "区画", R("BACKGROUND")),
    ("surfaceContainerHigh", "colorSurfaceContainerHigh", "Container, high", "区画（高い）", R("BACKGROUND")),
    ("surfaceContainerHighest", "colorSurfaceContainerHighest", "Container, highest", "区画（最も高い）", R("BACKGROUND")),
    ("error", "colorError", "Error", "エラー", R("ERROR")),
    ("onError", "colorOnError", "On error", "エラーの上の文字", R("BACKGROUND")),
    ("errorContainer", "colorErrorContainer", "Error container", "エラーの区画", R("BACKGROUND")),
    ("onErrorContainer", "colorOnErrorContainer", "On error container", "エラーの区画の上の文字", R("ERROR")),
    ("outline", "colorOutline", "Outline", "輪郭線", R("OUTLINE")),
    ("outlineVariant", "colorOutlineVariant", "Outline, quiet", "輪郭線（控えめ）", R("OUTLINE_VARIANT")),
    ("scrim", None, "Scrim behind sheets and dialogs", "シートやダイアログの後ろの幕", R("BACKGROUND")),
]


def snake(camel):
    return "".join("_" + c if c.isupper() else c.upper() for c in camel)


SCHEME_ROLE = {}
for entry, attr, en, ja, default in SCHEME:
    name = "SCHEME_" + snake(entry)
    SCHEME_ROLE[entry] = name
    ROLES.append((name, "sk_" + name.lower(), "scheme", en, ja, default))

# Theme attribute -> role, beyond the scheme. Upstream's own attribute (appColorPrimary),
# AppCompat's and the platform's; the overlay holds no value.
ATTRS = [(attr, SCHEME_ROLE[entry]) for entry, attr, *_ in SCHEME if attr]
ATTRS += [
    ("android:windowBackground", "BACKGROUND"),
    ("elevationOverlayColor", "BACKGROUND"),
    ("colorAccent", "ACCENT"), ("android:colorAccent", "ACCENT"), ("appColorPrimary", "ACCENT"),
    ("colorControlNormal", "ICON"), ("android:colorControlNormal", "ICON"),
    ("colorControlActivated", "ICON_ACTIVE"), ("android:colorControlActivated", "ICON_ACTIVE"),
    ("colorControlHighlight", "LIST_PRESSED"), ("android:colorControlHighlight", "LIST_PRESSED"),
    ("android:textColorTertiary", "TEXT_HINT"), ("android:textColorHint", "TEXT_HINT"),
    ("android:textColorHighlight", "TEXT_SELECTION"), ("android:textColorLink", "LINK"),
    ("android:editTextColor", "FIELD_TEXT"), ("editTextColor", "FIELD_TEXT"),
    ("textColorAlertDialogListItem", "DIALOG_TEXT"), ("android:textColorAlertDialogListItem", "DIALOG_TEXT"),
]

# The house dialog theme (alertDialogTheme of the overlay): the dialog roles
DIALOG_ATTRS = [
    ("elevationOverlayColor", "DIALOG_GROUND"), ("elevationOverlayAccentColor", "SCHEME_SURFACE_TINT"),
    ("colorPrimary", "DIALOG_BUTTON_TEXT"),
    ("colorSurface", "DIALOG_GROUND"), ("colorSurfaceContainer", "DIALOG_GROUND"),
    ("colorSurfaceContainerLow", "DIALOG_GROUND"), ("colorSurfaceContainerLowest", "DIALOG_GROUND"),
    ("colorSurfaceContainerHigh", "DIALOG_GROUND"), ("colorSurfaceContainerHighest", "DIALOG_GROUND"),
    ("colorOnSurface", "DIALOG_TITLE"), ("colorOnSurfaceVariant", "DIALOG_TEXT"),
    ("android:textColorPrimary", "DIALOG_TEXT"), ("android:textColorSecondary", "DIALOG_TEXT"),
    ("textColorAlertDialogListItem", "DIALOG_TEXT"), ("android:textColorAlertDialogListItem", "DIALOG_TEXT"),
    ("colorControlNormal", "DIALOG_MARK"), ("colorControlActivated", "DIALOG_MARK"),
    ("android:colorControlNormal", "DIALOG_MARK"), ("android:colorControlActivated", "DIALOG_MARK"),
]

# Literals upstream wrote into its own shapes: moved to a resource that is fed from a role.
#   resource name, role, alpha
LITERALS = [
    ("sk_lit_onboarding_success_ground", "STATUS_OK", 0.10),  # drawable/onboarding_success_bg.xml, was #1A4CAF50
]

INFLATER = "af.shizuku.manager.shiroikuma.ShiroikumaViewInflater"
by_name = {r[0]: r for r in ROLES}
assert len(by_name) == len(ROLES), "a role name is used twice"
assert len({r[1] for r in ROLES}) == len(ROLES), "a preference key is used twice"
section_keys = [s[0] for s in SECTIONS]
for r in ROLES:
    assert r[2] in section_keys, r
for a, r in ATTRS + DIALOG_ATTRS:
    assert r in by_name, r
assert sum(1 for r in ROLES if r[5] == Y) == 1 and sum(1 for r in ROLES if r[5] == K) == 1


def rgba(h):
    v = int(h[1:], 16)
    return [(v >> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255]


def value(name):
    d = by_name[name][5]
    if isinstance(d, str):
        return rgba(d)
    if d[0] == "=":
        c = value(d[1])
        return [int(c[0] * d[2]), c[1], c[2], c[3]] if len(d) == 3 else c
    a, b = value("BACKGROUND"), value("ACCENT")
    return [255] + [round(a[i] + (b[i] - a[i]) * d[1]) for i in (1, 2, 3)]


def hexs(c):
    return "#%02X%02X%02X%02X" % tuple(c)


def kdefault(d):
    if isinstance(d, str):
        return "0x%s.toInt()" % d[1:]
    if d[0] == "=":
        return "of(SkRole.%s)" % d[1] if len(d) == 2 else "alpha(of(SkRole.%s), %sf)" % (d[1], d[2])
    return "mix(%sf)" % d[1]


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'")


def write(path, lines):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))


J = "manager/src/main/java/af/shizuku/manager/shiroikuma/chrome/SkRoleTable.kt"
RES = "manager/src/main/res/"
HEAD = "GENERATED by tools/shiroikuma/gen_roles.py — edit the table there, never this file."

# ---- SkRoleTable.kt --------------------------------------------------------------------------
kt = ["// " + HEAD, "", "package af.shizuku.manager.shiroikuma.chrome", "",
      "import af.shizuku.manager.R", "import androidx.annotation.ColorRes", "import androidx.annotation.StringRes", "",
      "/** A top-level section of the 白い熊 雫 UI page, in built order */",
      "enum class SkSection(", "    val key: String,", "    @StringRes val labelRes: Int,", ") {"]
kt += ["    %s(\"%s\", R.string.sk_section_%s)," % (k.upper(), k, k) for k, _, _ in SECTIONS]
kt += ["}", "", "/**", " * One settable colour. [key] is its preference key (absent = the default); [colorRes] is the",
       " * colour resource the theme overlay names for it, fed at run time by SkPalette.", " */",
       "enum class SkRole(", "    val key: String,", "    val section: SkSection,", "    @StringRes val labelRes: Int,",
       "    @ColorRes val colorRes: Int,", ") {"]
for n, key, sec, *_ in ROLES:
    low = n.lower()
    kt.append("    %s(\"%s\", SkSection.%s, R.string.sk_role_label_%s, R.color.sk_role_%s)," % (n, key, sec.upper(), low, low))
kt += ["}", "", "/** The default of [role]: the two primaries are written here once, everything else derives */",
       "internal fun skRoleDefault(", "    role: SkRole,", "    of: (SkRole) -> Int,", "    alpha: (Int, Float) -> Int,",
       "    mix: (Float) -> Int,", "): Int =", "    when (role) {"]
kt += ["        SkRole.%s -> %s" % (r[0], kdefault(r[5])) for r in ROLES]
kt += ["    }", "",
       "/** A literal upstream wrote into a shape of its own, now a resource fed from [role] at [alpha] */",
       "internal class SkLiteral(", "    @ColorRes val colorRes: Int,", "    val role: SkRole,", "    val alpha: Float,", ")", "",
       "internal val SK_LITERALS: List<SkLiteral> =", "    listOf("]
kt += ["        SkLiteral(R.color.%s, SkRole.%s, %sf)," % l for l in LITERALS]
kt += ["    )", ""]
write(J, kt)

# ---- sk_roles.xml ----------------------------------------------------------------------------
x = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Fork: the colour ROLES as resources. " + HEAD,
     "     Each name is fed at run time by SkPalette with the colour its role has (Android 11+).",
     "     The values here are each role's computed default, which an older system shows.",
     "     Default values/ only: a qualified copy (values-night/, values-v31/) would beat the run-time value. -->",
     '<resources xmlns:tools="http://schemas.android.com/tools" tools:ignore="UnusedResources">']
x += ['    <color name="sk_role_%s">%s</color>' % (r[0].lower(), hexs(value(r[0]))) for r in ROLES]
for name, role, a in LITERALS:
    c = value(role)
    x.append('    <color name="%s">%s</color>' % (name, hexs([int(c[0] * a), c[1], c[2], c[3]])))
x += ["</resources>", ""]
write(RES + "values/sk_roles.xml", x)

# ---- strings ---------------------------------------------------------------------------------
for directory, si, ri in (("values", 1, 3), ("values-ja", 2, 4)):
    s = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Fork: labels of the colour roles and their sections. " + HEAD + " -->",
         '<resources xmlns:tools="http://schemas.android.com/tools" tools:ignore="UnusedResources,MissingTranslation,ExtraTranslation">']
    s += ['    <string name="sk_section_%s">%s</string>' % (sec[0], esc(sec[si])) for sec in SECTIONS]
    s += ['    <string name="sk_role_label_%s">%s</string>' % (r[0].lower(), esc(r[ri])) for r in ROLES]
    s += ["</resources>", ""]
    write(RES + directory + "/strings_sk_roles.xml", s)

# ---- sk_theme.xml ----------------------------------------------------------------------------
item = lambda a, r: '        <item name="%s">@color/sk_role_%s</item>' % (a, r.lower())
t = ['<?xml version="1.0" encoding="utf-8"?>',
     "<!-- Fork: the 白い熊 theme overlay, applied LAST to every activity theme in code",
     "     (ThemeDelegateImpl -> SkTheme.install), and the house dialog theme it names.",
     "     " + HEAD,
     "     It holds no colour value: every colour attribute upstream's layouts and Material's widgets",
     "     read is pointed at a role colour resource (sk_roles.xml), which SkPalette feeds at run time.",
     "",
     "     Two rules live in the role DEFAULTS, not here: every *Container role is flat (the background),",
     "     because Material composites containers as primary-over-surface and yellow over black is",
     "     olive; and the tint of raised surfaces is clear. elevationOverlayEnabled stays off for the",
     "     same reason — never re-enable it while the palette is yellow on black. -->",
     "<resources>",
     '    <style name="ThemeOverlay.Shiroikuma" parent="">']
t += [item(a, r) for a, r in ATTRS]
t += ['        <item name="android:textColorPrimary">@color/sk_text_primary</item>',
      '        <item name="android:textColorSecondary">@color/sk_text_secondary</item>',
      '        <item name="elevationOverlayEnabled">false</item>',
      "        <!-- Dialogs raised by upstream screens follow the house look too. -->",
      '        <item name="alertDialogTheme">@style/Theme.Shiroikuma.Dialog</item>',
      '        <item name="android:alertDialogTheme">@style/Theme.Shiroikuma.Dialog</item>',
      '        <item name="materialAlertDialogTheme">@style/Theme.Shiroikuma.Dialog</item>',
      "        <!-- every inflated button, switch, mark and dialog button is drawn from its roles -->",
      '        <item name="viewInflaterClass">%s</item>' % INFLATER,
      "    </style>", "",
      "    <!-- The house dialog: the dialog roles; its panel (ground and frame) is drawn in code by",
      "         SkPanelDrawable, which drawable/shiroikuma_dialog_bg.xml names. -->",
      '    <style name="Theme.Shiroikuma.Dialog" parent="Theme.Material3.Dark.Dialog.Alert">',
      '        <item name="elevationOverlayEnabled">false</item>']
t += [item(a, r) for a, r in DIALOG_ATTRS]
t += ['        <item name="android:windowBackground">@drawable/shiroikuma_dialog_bg</item>',
      '        <item name="buttonBarPositiveButtonStyle">@style/Theme.Shiroikuma.Dialog.Button</item>',
      '        <item name="buttonBarNegativeButtonStyle">@style/Theme.Shiroikuma.Dialog.Button</item>',
      '        <item name="buttonBarNeutralButtonStyle">@style/Theme.Shiroikuma.Dialog.Button</item>',
      "        <!-- the Material dialog theme names Material's own inflater again -->",
      '        <item name="viewInflaterClass">%s</item>' % INFLATER,
      "    </style>", "",
      '    <style name="Theme.Shiroikuma.Dialog.Button" parent="Widget.Material3.Button.TextButton.Dialog">',
      '        <item name="android:textColor">@color/sk_role_dialog_button_text</item>',
      '        <item name="rippleColor">@color/sk_role_list_pressed</item>',
      "    </style>", "</resources>", ""]
write(RES + "values/sk_theme.xml", t)

counts = {}
for r in ROLES:
    counts[r[2]] = counts.get(r[2], 0) + 1
print(len(ROLES), "roles,", len(ATTRS), "overlay attributes,", len(DIALOG_ATTRS), "dialog attributes")
print(", ".join("%s %d" % (k, counts.get(k, 0)) for k in section_keys))
