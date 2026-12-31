# 性能とサイズの基準値（Phase 0）

指示書 §12 Phase 0 と §13-1 の判断材料。Fold8 実機で測り、表を埋める。

## 測り方

事前に端末の「開発者向けオプション → アニメーションスケール」を 1x のままにし、省電力をオフにする。各値は 5 回測って中央値を取る。

### 1. コールドスタート（アプリを強制停止してから起動）

HomeActivityはホームの役割を持たないとonResumeで自ら終了する。対象を既定ホームに選択した上で、前面のActivity名も確認すること。開始前の既定ホームを控え、終了後に戻す。既定を変えない場合はPaletteActivityで通常起動だけを確認し、ホームの実測値には含めない。

```bash
adb shell am force-stop app.rinmado.palette
adb shell am start -W -n app.rinmado.palette/.HomeActivity | grep TotalTime
```

計測対象の Activity を差し替えて同様に測る。

| 対象 | コマンドの `-n` |
|--|--|
| 現行版 1.0.2 (80) | `app.rinmado.palette/.HomeActivity`（旧 APK を入れた状態で） |
| Phase 0 `HomeActivity`（Java のまま、Gradle ビルド） | `app.rinmado.palette/.HomeActivity` |
| Phase 0 debug `BaselineActivity`（空の Compose） | `app.rinmado.palette/.ui.BaselineActivity` |

### 2. ホーム復帰（他アプリから HOME キー）

対象 Activity を既定のホームに設定してから、Chrome などを開き、HOME を押す。

```bash
adb logcat -c
adb shell input keyevent KEYCODE_HOME
adb logcat -d | grep -E "ActivityTaskManager: Displayed .*app.rinmado.palette"
```

`Displayed ... +NNNms` の値を記録する。

### 3. APK サイズ

```bash
ls -l build/Rinmado-unsigned.apk          # Phase 0（bash build.sh の出力）
ls -l build/rinmado-unsigned.apk           # 現行版（旧 build.sh の出力）
```

### 4. 画面の dp 実測（スクリーンショットテストの固定値に使う）

```bash
adb shell wm size      # 例: Physical size: 1080x2520
adb shell wm density   # 例: Physical density: 420
```

dp = px × 160 ÷ density。外画面・内画面それぞれ、折りたたみ状態を変えて測る。

## 結果

| 指標 | 現行 1.0.2 (80) | Phase 0 HomeActivity | Phase 0 BaselineActivity | 差（Phase 0 − 現行） |
|--|--|--|--|--|
| コールドスタート TotalTime（中央値, ms） | 未測定 | 未測定 | 未測定 | 未判定 |
| ホーム復帰 Displayed（中央値, ms） | 未測定 | 未測定 | 未測定 | 未判定 |
| 未署名 release APK サイズ（bytes） | 5,191,028 | 28,014,506 | debugのみ | +22,823,478 |

| 画面 | px | density | dp（幅 × 高さ） |
|--|--|--|--|
| 外画面 | 未測定 | 未測定 | 未測定 |
| 内画面 | 未測定 | 未測定 | 未測定 |

## §13-1 の判断

ホーム復帰の差が +100ms 以上、または APK の差が +8MB 以上の場合も続行する（2026-12-22）。その場合は Phase 6 に baseline profile の生成を追加する。

- 該当: はい（APKサイズ）
- 記入日 2026-12-22
- Fold8はadb未接続。実測のない欄に仮想端末の値は入れていない。実機測定ではdebug署名の標準版を現行版に上書きしないこと。trialから計測する場合、コンポーネントは `app.rinmado.palette.trial/app.rinmado.palette.HomeActivity` と `app.rinmado.palette.trial/app.rinmado.palette.ui.BaselineActivity`。別IDのため設定引き継ぎ試験には使えない。
- 未署名同士で比較。現行版は候補80の保存済みビルド。今回の移行元 ac6f346 は同じ80に不具合修正7件を含む。移行元の旧方式（5,196,405 bytes）との差も +22,818,101 bytes。R8未適用。§13-1に従いPhase 6でbaseline profileを生成し、サイズ削減の効果は別途調べる。

## Step 3 の縮小効果

`./gradlew :app:assembleStandardRelease` の未署名 standard、versionCode 81。1 MB = 1,000,000 bytes。

| 条件 | bytes | MB |
|---|---:|---:|
| Step 2 配布控え f14ef47 | 28,958,665 | 28.96 |
| H4 後、縮小前 | 28,962,633 | 28.96 |
| 同じソースで R8 とリソース縮小 | 7,997,832 | 8.00 |

縮小前から 72.4% 減。12 MB 以下の目標を達成。この時点ではアプリ独自のプロファイルは未追加。辞書の非圧縮を確認した。

## Step 3 の Baseline Profile

採取元は `a7c9019`、Android 15（API 35）仮想端末。アプリ独自の規則は 1,235 行（クラス 116、メソッド 1,119）。`androidx.profileinstaller:profileinstaller:1.4.0` は既存の推移依存であり、依存の追加はない。R8 単独の比較は上表を参照。

[Android の手動生成手順](https://developer.android.com/topic/performance/baselineprofiles/manually-create-measure)を使った。再採取は本番データのない検証用端末で行う。

1. 別コピーで trialRelease の縮小と難読化を無効にし、検証用デバッグ署名で非デバッグ版を作る。アプリ ID は `app.rinmado.palette.trial`。この設定を配布用に残さない。
2. 試験ホームに設定し、ProfileInstallReceiver の SKIP_FILE で既存プロファイルの自動適用を止める。停止後に `cmd package compile -f -m verify`、`pm art clear-app-profiles` でそのパッケージの状態を初期化。
3. ホーム起動、ABC で cal を入力、一覧、通知のアプリ別設定、ウィジェット配置、ホーム復帰を2周。SAVE_PROFILE の送信後に停止し、`pm dump-profiles --dump-classes-and-methods` で ART の記録を取り出す。
4. `app/rinmado/palette/` のみ選び、インラインキャッシュ、検証専用クラス、BuildConfig と D8 合成クラスを除いて重複を取り除く。`app/src/main/baseline-prof.txt` に置き、通常の standardRelease で R8 を通す。APK 内の `assets/dexopt/baseline.prof` と `baseline.profm` を確認する。

これは起動時間を測った結果ではない。A9 の比較は同一 Fold8 の実測で行う。A11 は所有者が同じ鍵で署名した standard で行い、別 ID の trial は使用しない。


## 0.3.0-preview.1（93）の比較

2026-12-29、旧版0.2.2-preview.1（92、署名済）のAPKは8,103,837バイト、新版（93、所有者署名済）は8,152,989バイト。両版とも12MB以下。標準APKの権限は同一。

合成連絡先4,000件・文書1,999件 (Robolectric) のABBA・BAAB測定、両版各条件120回の経過時間（中央値 / p95 ms）。

| 条件 | 旧版 | 新版 |
|---|---:|---:|
| 通常 | 1.412 / 2.705 | 1.392 / 2.498 |
| 時計更新後 | 13.582 / 21.921 | 13.766 / 22.746 |
| 復帰 | 13.177 / 19.994 | 12.880 / 21.125 |

Android 15仮想端末で同じ84個の合成アイコンを使い、各段階で3回のmeminfoを取得した中央値。旧署名済標準版と新縮小試用版の総PSS (KiB)。

| 状態 | 旧版 | 新版 |
|---|---:|---:|
| ホーム | 35,092 | 34,255 |
| 一覧スクロール後 | 59,970 | 51,238 |
| 360×800→820×760→780×360→360×800dp切替後 | 61,906 | 47,241 |
| ホーム復帰後 | 61,736 | 46,917 |

画面寸法変更後の総PSSは23.7%減。Fold8の実機性能、電池、発熱は未測定。内蔵アナログ時計・月間カレンダー・電池を追加して保存し、画面寸法変更・再起動後に配置の画像が一致することを仮想端末で確認した。

## 0.3.1-preview.1（94）

所有者署名済み標準APKは8,206,517バイト（旧93は8,152,989バイト、+53,528バイト）。権限一覧は同一。Fold8実機性能は引き続き未測定。

## 0.3.1-preview.2（95）

所有者署名済み標準APKは8,206,517バイト（94と同じ）。権限一覧は同一。4構成596試験、455枚×4の画像比較、通常・Security・UI Lint、標準と試用のビルドが成功。Mac上のJUnitでは各構成の画像テストが26.08〜26.688秒、その他が4.939〜5.629秒。Fold8実機性能は引き続き未測定。

## 0.3.1-preview.3（96）

所有者署名済み標準APKは8,206,517バイト（95と同じ）。標準未署名APKは8,189,728バイト（95未署名と同一）、権限一覧も同一。Android 15検証用AVDでObtainiumによる95から96への上書きに成功。4構成628試験、463枚×4の画像比較、通常・Security・UI Lint、標準/試用ビルドが合格。Android 15仮想端末で、検索ショートカットとHOMEの専用ABCの待機・入力時のキー座標を3サイズで照合した。Fold8実機は継続確認。

純粋な検索順位処理の比較。MacのJDK17、合成候補5,002件・学習履歴600件、固定5検索語を1回200ウォームアップ・300測定、旧→新→新→旧、新→旧→旧→新の順で各版4回。各回の中央値の中央値は旧0.3405 → 新0.3530ms、各回のp95の中央値は0.4035 → 0.4165ms。合成のCamera候補は旧「cam」→新「c」で先頭になった。索引取得やCompose描画・端末実性能を含まない。Android 15仮想端末では「clock」でClockを3回起動した後に「c」でClockが先頭になることも確認した。

## 0.3.1-preview.4（97）

所有者署名済み標準APKは8,222,901バイト。Android 15の専用AVDでObtainiumから96→97への上書きを確認。標準未署名APKは8,206,112バイト（96未署名8,189,728バイトから16,384バイト、約0.20%増）。試用Releaseは8,214,332バイト。権限一覧は96と一致。ローカルの4構成644試験（各161件）、463枚×4の画像比較、通常Lint、Security Lint、UI lint、標準Release、試用Debug/Releaseのビルドが合格した。463枚の候補画像について、設定アイコンのみの129枚とホーム編集・配置・通知の56枚の差分を確認して更新した。

専用Android 15 AVDで、3ボタンおよびジェスチャーナビ、単色および壁紙、360×800・820×760・780×360dp相当の16ステップについて、待機・入力・復帰のABC座標、入力受付、下端の余白を照合した。さらに入力中の16ステップの寸法変更で検索語が保持された。初回97候補で3ボタンナビの一時的な消失とキー位置の変化を確認し、ナビゲーションの非表示時もシステムが報告する安定したInsetsを用いるよう改めた。同じ手順の再検査では全ステップでABCがナビ領域より上にあり、入力前後の位置が一致した。

Fold8実機での開閉・透過、TalkBack、初打と電力の実測は継続する。画面切替を模擬したAVDで物理的なヒンジ開閉の受入を代替しない。

## 0.3.1-preview.5（98）候補

公開97と98の合成検索をMac上のJDK 17・Robolectric API 34で比較した。連絡先4,000件・文書1,999件、同一検索語「ka」。通常、時計更新後、復帰の条件を各回6回ウォームアップ・30回測定し、97→98→98→97、98→97→97→98の順で各条件120回ずつ集計した。各版の候補ID・並び順を照合し、復帰時の提供元の読み込み回数は連絡先・文書各1回だった。

| 条件（経過時間、ms） | 97 中央値 / p95 | 98 中央値 / p95 |
| --- | ---: | ---: |
| 通常の候補確定 | 1.167 / 4.120 | 1.201 / 2.849 |
| 時計更新から候補確定 | 8.332 / 17.090 | 7.796 / 16.742 |
| 復帰から候補確定 | 8.593 / 17.507 | 7.715 / 15.228 |
| 復帰時のホーム用カタログが利用可能になるまで | 6.967 / 16.012 | 0.224 / 0.427 |

最後の行は97の読み込み完了と98のホーム用データの早期通知時点を比較したもので、メインスレッドへの配信・描画・端末の提供元との通信は含まない。検索自体は任意の提供元も読み込んでから確定する。1セット目では時計更新後のp95が10%を超えて悪化したため順序を反転して再計測し、全120回を集計した。個々の回にはばらつきがある。実機の初打、振動、描画遅延・発熱・電力は未測定。
