# リリース記録

再現ビルドの代わりに、配布した署名済み APK の SHA-256 を記録する（指示書 §13-4）。`bash build.sh --sign ...` が末尾に出力する値を貼る。

| versionName | versionCode | 日付 | SHA-256 | 備考 |
|--|--|--|--|--|
| 1.0.2 | 80 | 2026-12-22 | 89f067cbcf4f8dcbf3c33f82b246b8b8ac4114ab784ba53039f996b774441dbd | 比較用の署名済み検収候補 |
| 2.0.0 | 81 | 未配布 | 署名後に記入 | キーボードホーム。復旧用 81 と同じ番号のため公開前に再確認 |
| 2.0.1 | 82 | 試用のみ | 同梱の SHA256SUMS.txt 参照 | 余白と一線、配置編集、本文の全体設定、一覧の一体スクロール。trial debug。 |
| 2.0.2 | 83 | プレリリース | GitHub Releases の SHA256SUMS.txt | ホーム上の直接操作、テーマ、一覧、頻度順の改善。trial release（開発用署名）。 |

試用版のビルドは `./gradlew -PsignTrialForTesting=true :app:assembleTrialRelease`。R8 とリソース縮小を有効にし、trial だけをローカルの開発用証明書で署名する。別環境で作った APK は署名が異なるため、そのまま上書きできない。

## 2.0.2（83）の標準版の署名と受入

配布用の署名は鍵の所有者がローカルで行う。GitHub Actions では未署名の標準版とデバッグ用の検証版を扱う。

1. リポジトリのルートで `git status --short` と `git rev-parse HEAD` を確認し、対象コミットを記録する。JDK 17、Android SDK Platform 36 と Build Tools 35.0.0、36.0.0 を用意して `JAVA_HOME` と `ANDROID_HOME` を設定する。
2. `bash tools/ci.sh` を実行する。出力された未署名 APK の ID は `app.rinmado.palette`、versionName は `2.0.2`、versionCode は `83`。既に導入した端末のコードを確認する。既存ビルドとの衝突があれば公開前に番号を見直す。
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
