# Rinmado — キーボードホーム

**ホームで `ka` と打つと、カレンダーやカメラがキーボードのすぐ上に並びます。**

Rinmado は、日本語のアプリ名をローマ字で探せる Android ランチャーです。ホームには専用の ABC キーボードが常にあり、入力していないときは検索欄で通知を確認できます。折りたたみ端末の内画面では、時計や予定と検索欄を左右に並べられます。

**Android 13 以降 · 日本語 UI · 正式配布版 0.3.1-preview.6（99）**　ホーム復帰、専用ABCの押し心地、検索とアプリ一覧の即応性を改善しました。通知の表示制限は移行時も保持します。　[English quick start](#english-quick-start)

[Obtainium に追加](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22app.rinmado.palette%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fairmum%2Frinmado%22%2C%22author%22%3A%22airmum%22%2C%22name%22%3A%22Rinmado%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22sortMethodChoice%5C%22%3A%5C%22date%5C%22%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22Rinmado-%5B0-9.%5D%2B%5B.%5Dapk%24%5C%22%7D%22%7D) · [正式版 APK](https://github.com/airmum/rinmado/releases/download/v0.3.1-preview.6/Rinmado-0.3.1.6.apk) · [リリース情報](https://github.com/airmum/rinmado/releases/tag/v0.3.1-preview.6) · [配布版のソース](https://github.com/airmum/rinmado/tree/v0.3.1-preview.6) · [SHA-256](https://github.com/airmum/rinmado/releases/download/v0.3.1-preview.6/SHA256SUMS.txt)

> **通知へのアクセスは任意です。** 許可すると、初期設定では通知本文がホームに表示されます。認証コードや金額を自動で伏せる機能はありません。[本文を隠す方法](#通知の表示範囲)

<p align="center">
  <img src="app/src/test/screenshots/screens/360-notnight-1.0/SignalSearch.png" width="25%" alt="外画面で ka を入力し、キーボードの上にカレンダーとカメラが並んだ画面">
  <img src="app/src/test/screenshots/screens/820-night-1.0/Signal.png" width="60%" alt="内画面のダークモード。左に時計と予定、右におすすめ、通知とキーボード">
</p>

*外画面と内画面の「点と線」。画像のアプリ、予定、通知はテスト用です。*

**以前の正式版からの更新**　標準版をアンインストールせず、上書きしてください。更新後にウィジェットの配置と通知の表示範囲を確認してください。更新を拒否された場合は、アプリのデータを消さずに現在の版と表示された理由を確認してください。

## まず試す

1. 正式版 APK をインストールし、アプリ一覧から **Rinmado** を開きます。既定のホームを変更せずに試せます。
2. ABC でアプリ名の読みを入力し、候補をタップします。「電話」なら `denwa` で探せます。日本語で入力するときは「あ」を押して端末のキーボードを開きます。
3. 常用する場合は Android の「設定」→「標準アプリ」→「ホームアプリ」で選びます。One UI Home など元のホームにも同じ場所から戻せます。

### Obtainium で更新する

Android でこのページ上部の「Obtainium に追加」を開き、内容を確認して登録します。アプリ一覧を下に引いて更新を確認してください。

手動で登録する場合は、[Obtainium](https://obtainium.imranr.dev/) に `https://github.com/airmum/rinmado` を追加し、「プレリリースを含める」をオフにします。並び順は公開日順、APKフィルターは `Rinmado-[0-9.]+[.]apk$`、アプリIDは `app.rinmado.palette` です。今回の配布ファイルは `Rinmado-0.3.1.6.apk`、アプリ内の版名は `0.3.1-preview.6`（99）です。

**「Rinmado 検証」「Rinmado 試用版」をお使いの方へ**　正式版は別アプリです。試用版を残したまま正式版をインストールし、Obtainium の登録先も正式版に切り替えてください。設定は「ヘルプと復旧」で書き出して取り込めます。ウィジェットの配置や起動履歴、権限は引き継がれません。試用版自身への固定やキー割り当ては、正式版のアプリ一覧から設定し直してください。通知アクセスを許可する前に、正式版の表示が「Rinmado 通知プレビュー」であることを確認してください。

## 入力前の背景を変える

- **ホーム**　「設定」→「見た目」で「待機中のキーボードを透過」をオンにします。単色ではホームの地色が、壁紙では時計やアプリ名の後ろまで壁紙が見えます。通知帯は残ります。初期設定はオフです。Fn や検索中は通常表示に戻ります。外部ホーム用の「おすすめ」は、個別の背景設定に従います。
- **検索ショートカット**　初期設定ではキーボードだけを表示し、直前の画面が見えます。背景のタップで検索を閉じます。従来の表示に戻すには「設定」→「入力と検索」で「入力前はキーボードだけを表示」をオフにします。

どちらも文字を入力すると通常の検索表示に切り替わります。ショートカットの背後には他のアプリの内容がそのまま見えるため、画面共有時は注意してください。

104の開発候補では「入力と検索」→「検索対象」に追加の端末設定、Androidが公開する休止中のアプリ（アプリ情報を開く）、アプリ提供ショートカットの選択肢を用意しています。すべて既定はオフです。ショートカットの検索はAndroidにより許可されたホームでのみ利用可能です。Galaxyのディープスリープ固有情報へのアクセスやアプリの自動有効化は行いません。既存のカレンダー、連絡先、フォルダも同じ分類で設定します。

## テーマを選ぶ

ホームの設定アイコン→「見た目」→「テーマと配色」で選び、「適用」を押します。明暗は端末に合わせることもできます。

0.2.0 で **二色刷り** を追加しました。青と朱を重ねた時計の区切り、予定の印、空白キーが特徴です。入力中は選択行の「開く」と決定キーに同じ矢印が現れます。既定の生成り・墨黒と、既存の配色はそのまま使えます。

| 二色刷り・ライト | 二色刷り・ダーク |
|---|---|
| ![二色刷りの待機画面](app/src/test/screenshots/screens/360-notnight-1.0/Riso.png) | ![二色刷りの検索結果](app/src/test/screenshots/screens/360-night-1.0/RisoSearch.png) |

- **点と線**　ドットの時計と円い文字キー。赤い決定キーと同じ色で、開く候補を示します。
- 端末の色、Rinmado ブルー、生成り・墨黒も選べます。初期設定は生成り・墨黒です。

## よく使う操作

| 操作 | 使い方 |
|---|---|
| 検索結果から開く | 入力欄のすぐ上が先頭候補です。名前や別名の完全一致を優先し、次に Rinmado からよく開くアプリを並べます。 |
| アプリ一覧を開く | 検索欄の右の9点ボタンをタップ。ホームで入力欄が狭い場合は入力をやめ、待機中の9点ボタンから開けます。検索ショートカットでは「⋮」→「アプリ一覧」から開けます。キーボードが隠れ、右端の頭文字をタップして移動できます。絞り込みのない一覧の先頭で下にスワイプするか、一覧で Rinmado をタップするとホームに戻ります。 |
| ショートカットを使う | Fn を押すとキーに操作名とアイコンが現れます。Fn が有効な間に文字キーを長押しすると、割り当てを変更できます。 |
| ウィジェット画面を開く | 割り当てた方向にスワイプし、逆方向にスワイプするとホームに戻ります。縦方向はスクロールの端から操作します。余白の長押しで配置を編集できます。 |
| ウィジェットを動かす | ホーム上で長押ししたまま移動します。枠の丸をドラッグするとサイズが変わり、指を離すと保存されます。余白をタップすると枠が消えます。 |
| ウィジェットを追加する | ホームの余白を長押しして「ホームを編集」→「ウィジェットを追加」から選び、「完了」で保存します。外画面でも他社製のものを使うには「設定」→「ウィジェット」→「外画面のウィジェット」をオンにします。 |
| 配色やキーを変える | ホームの設定アイコンをタップします。明暗と配色は「見た目」、キーの押し心地や振動は「入力と検索」で変更できます。 |

「設定」→「おすすめと学習」→「Rinmado のおすすめ表示」で、今の場面での扱いを選べます。初期設定は「除外」です。「固定」でおすすめの先頭グループに置き、「自動」でほかのアプリと同じ並び順に戻せます。どの設定でも一覧と検索には表示します。

端末に候補がある間、Web検索先の行を畳みます。Web検索は入力欄の外向き矢印から選べます。候補の取得に失敗したら再試行できます。日本語の変換中や候補の更新中は「開く」の表示を外します。

端末のキーボードが表示されない場合、変換中を除いて約1.5秒で専用ABCに戻ります。アプリ一覧の絞り込み中に戻るか、一覧の先頭で下にスワイプすると、まず絞り込みを解除します。

### 0.3で追加した設定と操作

- 待機透過ではキーと検索・通知欄の背景も消せます。「見た目」からAndroidの壁紙選択画面を開けます。通知詳細では「元アプリで開く」を延期などより先に配置します。
- Bluetooth・Wi-Fiの接続を取得できない場合は通常のおすすめを表示し、場面固有の学習を保留します。アプリ単位の一般的な利用回数と短い検索語の学習は継続します。外部のおすすめウィジェットは更新時に単発で接続を確認します。
- アプリを長押しし「学習を消去」を選ぶと、同じパッケージの起動履歴と短い検索語、回数を消せます。別名、固定・除外、通知の制限は保持します。再インストール時にも学習を保持するので、不要になったアプリの学習を消す場合はアンインストール前に操作してください。
- 数式のような完全一致のアプリ名・別名は計算結果より先に表示します。数式の頭に `=` を付けると計算を明示できます。
- おすすめの利用履歴による順序は画面消灯まで保ちます。固定・除外や場面など明示設定の変更はその場で反映します。
- 内蔵のアナログ時計、月間カレンダー、電池残量を追加できます。「設定」→「ウィジェット」から配置、位置、サイズや外部ホーム用のおすすめを調整できます。

### 0.3.1-preview.1（94）の変更

- 設定のグループと検索結果を整理し、検索欄が狭い場合に限って「その他」にアプリ一覧を表示します。
- 内蔵ウィジェットは追加時に実際の見本を表示します。時計、カレンダー、電池残量などのデザインと配置編集を改善しています。
- ホームとウィジェット間のスワイプに方向のある動きと、ドラッグ中の視覚的な追従を追加します。

### 0.3.1-preview.2（95）の変更

- 見た目からアナログ時計とホームのカレンダーを選べます。待機ホームはスクロールせず、画面に収まるおすすめを表示します。残りのウィジェットはウィジェット画面で利用できます。
- 通知帯の送信元と本文の階層、通知一覧の絞り込み、元アプリを開く操作を改善します。
- 点と線・二色刷りの内蔵時計とカレンダーの表現を各テーマに合わせます。青磁と杏は廃止し、旧設定から生成り・墨黒に移行します。

### 0.3.1-preview.3（96）の変更

- 検索ショートカットではホームと同じ位置・サイズの専用ABCを既定にし、背後のアプリを見ながら入力できます。端末キーボードの選択も使えます。
- 検索で開いたアプリの短い語・接頭語を学習し、繰り返し使うアプリを少ない入力で見つけやすくします。完全一致や明示した別名の優先は維持します。

### 0.3.1-preview.4（97）の変更

- ホームの設定アイコンから設定へ直接進めます。長押しでホーム操作メニューを表示します。ホーム編集からアナログ時計・カレンダーやウィジェット追加を選べます。
- ホームのウィジェットの選択・位置・サイズ調整を改善し、編集内容を保存、取消できるようにしました。
- 通知一覧と詳細に「元アプリで開く」の動線を設け、詳細の展開と操作の位置関係を改善しました。
- 画面サイズ変更時のキー位置・ナビゲーション領域を安定させました。

### 0.3.1-preview.6（99）の変更

- 98・99の改善をまとめて配布します。ホーム復帰時の処理を整理し、連絡先やファイルの検索準備中もホーム用のアプリ情報を先に表示します。
- ABCは指が触れた時点で振動を返し、文字は通常のタップ完了時に入力します。振動設定、Fn、押下取消を維持します。
- アプリ一覧の絞り込み、検索結果の表示、時計や通知更新に伴う処理を効率化しました。
- 検索順位・学習と通知の表示制限は引き続き尊重しています。

## 通知の表示範囲

ホームの設定アイコン→「通知」で変更できます。

- **すべての本文を隠す**　「通知の本文を表示」をオフにします。アプリごとの設定は残ります。
- **アプリごとに選ぶ**　「アプリ別の通知表示」で「出さない」「名前だけ」「本文も」を選びます。一括変更もできます。
- **新しく追加したアプリの通知を出さない**　「新しいアプリの本文も表示」をオフにします。

移行時に保存済みの「名前だけ」「出さない」を維持します。通知元のアプリを削除して同じパッケージを再インストールしたときも、この制限を引き継ぎます。「本文も」のアプリは、Rinmado が削除を検知できた場合に新規アプリの設定に戻り、検知できなかった場合は以前の設定が残ります。以前の版ですでに変更・削除された設定は自動復元できません。

## データと権限

0.3では、端末内の候補がないことが確定すると、先頭のWeb検索先が「検索 ↵」で強調され、Enterでその検索先を開けます。入力欄の外向き矢印では別の検索先やリンクを選べます。URL形式の文字列を入力した場合や候補確定前に決定した場合は選択画面を開きます。

端末内だけで使うには「設定」→「入力と検索」→「Web検索先」で選択をすべて外してください。

「設定」→「おすすめと学習」で「起動履歴を記録」をオフにすると、過去の履歴も順位に使わなくなります。保存済みの起動履歴と短い検索語は「履歴の消去」で削除できます。通知本文や返信文は履歴に保存しません。

<details>
<summary>機能ごとの権限と設定の書き出し</summary>

| 権限・許可 | 使い道 |
|---|---|
| 通知へのアクセス | 通知の表示、返信、スヌーズ |
| `READ_CONTACTS` / `READ_CALENDAR` | 連絡先や予定の検索、次の予定の表示 |
| `CAMERA` | 背面ライトの操作。撮影はしません。 |
| `MODIFY_AUDIO_SETTINGS` / `EXPAND_STATUS_BAR` | 音量・着信音の操作、標準通知パネルの表示 |
| `BLUETOOTH_CONNECT` | 場面の切り替えに使う機器の接続確認 |
| `ACCESS_WIFI_STATE` / `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` | 場面の切り替えに使う Wi-Fi 名（SSID）の確認。位置の履歴は保存しません。 |
| フォルダの選択・ウィジェットの追加 | Android の確認画面で選んだ対象の利用 |

Rinmado は `INTERNET` 権限を要求しません。Android のクラウドバックアップと端末間移行からアプリのデータを除外しています。「データ・復旧と情報」（99では「ヘルプと復旧」）で書き出す設定ファイルには別名、機器名、Wi-Fi 名などが平文で含まれます。公開せず、信頼できるファイルだけを読み込んでください。起動履歴、フォルダのアクセス許可、ウィジェット配置は書き出し対象外です。

</details>

## レビューと不具合報告

Android 15 の仮想端末で動作確認しています。Galaxy Z Fold8 実機での継続利用や TalkBack の読み上げは未検証です。

操作感の感想や改善案、コードへのご意見は [Issues](https://github.com/airmum/rinmado/issues) へお願いします。不具合の報告には、機種、Android のバージョン、操作手順、期待した結果と実際の結果を添えてください。折りたたみ端末では、内画面と外画面のどちらで起きたかもお知らせください。

通知本文、個人情報、ログ、設定ファイルを投稿しないでください。脆弱性については[非公開での連絡手順](SECURITY.md)をご覧ください。

## English quick start

Rinmado is an Android launcher with a built-in keyboard. Type `ka` to find Japanese app names such as カメラ (Camera) and カレンダー (Calendar). On a foldable, you can search alongside your widgets. **The interface is in Japanese.**

1. On Android 13 or later, [download the APK](https://github.com/airmum/rinmado/releases/tag/v0.3.1-preview.6) and open **Rinmado**. The trial is a separate app. You can keep your current launcher. For updates, add [Rinmado to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22app.rinmado.palette%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fairmum%2Frinmado%22%2C%22author%22%3A%22airmum%22%2C%22name%22%3A%22Rinmado%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22sortMethodChoice%5C%22%3A%5C%22date%5C%22%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22Rinmado-%5B0-9.%5D%2B%5B.%5Dapk%24%5C%22%7D%22%7D).
2. Tap the nine-dot icon or **⋮ → アプリ一覧** to browse apps. Swipe down at the top to clear a filter, then again to return home. Touch and hold a widget to move it, then drag a handle to resize it.
3. Notification access is optional. If granted, message text appears by default, including verification codes. To hide it, turn off **設定 → 通知 → 通知の本文を表示**.
4. In 0.3, when there are no local matches, Enter opens the first enabled web search provider. The external-search icon opens the provider and link chooser. For local search only, deselect all providers under **設定 → 入力と検索 → Web検索先**.

[Feedback in English is welcome](https://github.com/airmum/rinmado/issues). Please keep personal data and notification content out of public comments.

## ソースとライセンス

<details>
<summary>標準版を自分でビルドする</summary>

この案内はタグ [`v0.3.1-preview.6`](https://github.com/airmum/rinmado/tree/v0.3.1-preview.6) の内容に対応しています。タグのソースを取得し、JDK 17、Android SDK Platform 36、Build Tools 35.0.0 と 36.0.0 を用意し、`JAVA_HOME` と `ANDROID_HOME` を設定します。

- 標準版のビルド　`bash build.sh` で未署名の APK を作成します。配布版の更新には同じ署名が必要です。
- テストとビルド　`bash tools/ci.sh`。詳細は[ビルドと署名の手順](docs/releases.md)を参照してください。

</details>

本体は [Apache License 2.0](LICENSE) です。日本語の読みには Mozc の辞書を加工して使用しています。[NOTICE](NOTICE) · [Mozc のライセンス](app/src/main/assets/MOZC-LICENSE.txt) · [辞書の利用条件](app/src/main/assets/MOZC-DICTIONARY.txt)

ホームと検索の設計にあたり、Key Launcher、Keyvy Launcher、[Quick Search](https://github.com/teja2495/quick-search)、[Kvaesitso](https://github.com/MM2-0/Kvaesitso) を参考にしました。標準通知パネルの開き方は Kvaesitso と [Lawnchair](https://github.com/LawnchairLauncher/lawnchair) の実装を参照しています。
