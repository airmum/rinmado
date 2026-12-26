# リリース記録

標準版は所有者が署名する。配布時には署名済み APK の SHA-256 を記録する。

| versionName | versionCode | 日付 | SHA-256 | 備考 |
|--|--|--|--|--|
| 0.1.1 | 85 | 2026-12-27 | bc076d712ae4f94e17c50465c7b86cde253cc10c311806a8533344af060a3051 | 標準版。点と線・青磁と杏を追加。内画面の仕切り線を廃止し、一覧と検索に Rinmado を表示。 |
| 0.1.0 | 84 | 2026-12-26 | 0387683e9c2e66b40a9ea14a1d76571f62395d6c035c75e8bd51b89d3d4d32a3 | [試用版](https://github.com/airmum/rinmado/releases/tag/v0.1.0)（開発用署名） |

正式版は `app.rinmado.palette`。タグは `v0.1.1`、公開ファイルは `Rinmado-0.1.1.apk` と `SHA256SUMS.txt`。Obtainium の正式版ではプレリリースを除外する。署名済み APK の検証、タグの照合、配布後の再取得とハッシュ照合を行う。

## 試用版の更新

- 試用版の ID は `app.rinmado.palette.trial`。表示バージョンを 0.1.0 から始め、既存のインストールを更新できるように内部の versionCode は 83 の次の 84 とした。以降も公開のたびに増やす。
- 同じ署名証明書を使用する。GitHub のプレリリースに `Rinmado-<versionName>-trial.apk` と `SHA256SUMS.txt` を添付する。タグは `v<versionName>`。Obtainium の登録リンクはリリース日順で、ファイル名の末尾が `-trial.apk` のものを選ぶ。
- 公開後に APK のハッシュと署名、Obtainium での検出と上書き更新を確認する。試用版の署名証明書の SHA-256 は `7e38c5cfd260ccf8db714f6c709d3503ddb12259c9c2957e2984fd212c48f036`。

試用版のビルドは `./gradlew -PsignTrialForTesting=true :app:assembleTrialRelease`。R8 とリソース縮小を有効にし、trial だけをローカルの開発用証明書で署名する。別環境で作った APK は署名が異なるため、そのまま上書きできない。

## 標準版の署名と受入

配布用の署名は鍵の所有者がローカルで行う。ローカルの検証スクリプトでは未署名の標準版とデバッグ用の検証版を扱う。

1. リポジトリのルートで `git status --short` と `git rev-parse HEAD` を確認し、対象コミットを記録する。JDK 17、Android SDK Platform 36 と Build Tools 35.0.0、36.0.0 を用意して `JAVA_HOME` と `ANDROID_HOME` を設定する。
2. `bash tools/ci.sh` を実行する。出力された未署名 APK の ID は `app.rinmado.palette`、versionName は `0.1.1`、versionCode は `85`。既に導入した端末のコードを確認する。既存ビルドとの衝突があれば公開前に番号を見直す。
3. 旧標準版と同じ署名用ディレクトリを使う。リポジトリ外に置いた通常ファイル `key.p12`（エイリアス `rinmado`）と `password` が必要。鍵とパスワードは共有せず、パスワードの値はコマンドに書かない。次のパスだけを置き換える。

```sh
bash build.sh --sign "/絶対パス/鍵ディレクトリ"
```

4. スクリプトが `build/Rinmado.apk` を作り `apksigner verify` を実行する。次のコマンドで署名証明書の SHA-256 を旧標準版と照合する。ファイルの SHA-256 は上表の配布記録に使う。

```sh
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs build/Rinmado.apk
shasum -a 256 build/Rinmado.apk
```

5. A11 は Fold8 上の 1.0.2（80）から、同じ鍵で署名した **standard** へ、アンインストールせず更新する。別 ID の trial での導入や JSON 読み込みでは代替できない。更新前に旧版の設定・配置・学習結果を控え、Android の設定から元のホームへ戻せることを確認する。更新後はこれらと通知の移行規則、再起動後の保持を照合する。異常時は元のホームに切り替え、データを消去しない。旧版への単純なダウングレードでの復旧は保証しない。
6. A9 の実測、A11、A12（最終 2 週間の Fold8 常用と未解決の違和感 0 件）を含む受入結果を確認する。GitHub の非公開脆弱性報告の受付を確認し、配布時に日付と署名済みファイルの SHA-256 を記入する。未署名 APK や trial を標準版として配布しない。
