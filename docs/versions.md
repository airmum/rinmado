# 依存バージョンの記録

`gradle/libs.versions.toml` の値と、その選定理由。変更したら必ずここも更新する（指示書 §5.1）。

## 方針

- Phase 0 では「組み合わせ実績のある安定版」を選ぶ。最新版への更新は Phase 0 完了後に別 PR で行う
- 一度に上げるのは 1 系統（AGP / Kotlin / Compose のいずれか）だけにし、`./gradlew test` が緑のまま進める

## 採用値（2026-12-22）

| 項目 | 値 | 備考 |
|--|--|--|
| Android Gradle Plugin | 8.13.0 | 8 系の最終安定ライン。compileSdk 36 対応。9.5 系（2026-10）への更新は Phase 0 完了後 |
| Gradle | 8.13 | AGP 8.13 の要求に合わせる |
| Kotlin / Compose Compiler plugin | 2.2.21 | 両者は同じ値にする。2.5.0（2026-12-02）は公開直後のため見送り。**注意: JetBrains の対応表では Kotlin 2.2 系の AGP 上限は 8.11.1 で、8.13 は完全サポート範囲外**（範囲外＝即不可ではない。Codex 監査 2026-12-22）。同期に失敗したら Kotlin を上げる |
| Compose BOM | 2026.04.01 | Compose 1.11 系。**1.12（BOM 2026.08.00）以降は compileSdk 37 と AGP 9 が必須**（公式 2026-08 リリース記事）のため、AGP 8.13 / compileSdk 36 と組む Phase 0 では 1.11 に固定。部品が使う API（`HapticFeedbackType.KeyboardTap` 1.9、`TextAutoSize` 1.8、`FlowRow` 1.8、共有遷移の安定版 1.10）はすべて 1.11 に含まれる。AGP 9 + compileSdk 37 への更新は Phase 0 完了後に別 PR（その際 `kotlin-android` プラグインは AGP 組み込み Kotlin に置き換える） |
| activity-compose | 1.10.1 | |
| lifecycle-viewmodel-compose | 2.9.4 | 0.1.1 で解決済みの実行時バージョンに宣言を統一 |
| Robolectric | 4.15.1 | `@Config(sdk = 34)` で実行 |
| JUnit | 4.13.2 | |
| compileSdk / targetSdk / minSdk | 36 / 36 / 33 | 旧版の `android-37.0` プラットフォームは compileSdk 36 に読み替え |

## 確認日と結果

| 日付 | 確認者 | 結果 |
|--|--|--|
| 2026-12-22 | Codex | 置換なし。JDK 17.0.21.1、Platform 36 r2、AGP既定Build Tools 35.0.0、署名検査36.0.0。Compose UI 1.11.0、Material3 1.4.0。StandardDebug 10テスト合格。StandardDebug / StandardRelease / TrialDebug、bash build.sh 成功。 |

## 参考（起案時点の検索結果）

- AGP: 9.5.x が最新（2026-10）。9 系は compileSdk 37 対応
- Compose: 2026-08 リリースが BOM 2026.08.00 = Compose 1.12。2026-11 リリースで 1.13
- Kotlin: 2.5.0 が 2026-12-02 公開。2.4 系は 2.4.21（2026-10-08）

## Phase 1のテストと配色

| 用途 | バージョン | 範囲 |
|---|---|---|
| Roborazzi | 1.46.1 | testImplementation のみ。記録・検証フラグはテストJVMに渡す。 |
| Material Color Utilities | 0.3.0 | 開発時に色を生成するためだけに使用。アプリには同梱しない。 |

2026-12-22に元の15部品をCompose UI 1.11.0、Material3 1.4.0でコンパイルした。ブランド配色はシード #174F95、Tonal Spot、コントラスト0からライトとダークの静的な色を生成した。端末配色が既定。

`./gradlew test` はStandardDebug / StandardRelease / TrialDebug / TrialReleaseともに14件合格し、除外0件。部品の画像照合は76枚×4構成で304件一致。Phase 1の未署名StandardReleaseは28,424,106 bytes。

## 0.2.0 と 0.2.1 の配布依存

`app/gradle.lockfile` は standardRelease と trialRelease の実行時の依存グラフを固定する。プラットフォーム定義を含む105モジュールを解決し、実ファイルは73点。両構成で同一だった。各POMと、ライセンスを継承する listenablefuture の親POM guava-parent 26.0-android を照合した。設定の「データ・復旧と情報」（99では「ヘルプと復旧」）からモジュール一覧と Apache License 2.0、別途 Mozc の表示を読める。

`./gradlew :app:verifyReleaseArtifacts` は配布対象の AAR と JAR の座標・ファイル名・SHA-256、および台帳と同梱一覧の一致を調べる。リリースのビルド前にも実行する。基準値は今回のローカル解決結果であり、初回取得元の真正性、テスト用ライブラリ、ビルドプラグイン、SDKの検証を兼ねない。Gradle本体はラッパーの配布ハッシュで照合する。 CIでは起動前に [Gradle Wrapper Validation](https://github.com/gradle/actions/blob/main/docs/wrapper-validation.md) を固定コミットで実行し、Wrapper JAR も独立に照合する。8.13 の JAR は [公式チェックサム](https://gradle.org/release-checksums/) の `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f` と一致した。

更新時は独立した作業ツリーで宣言を変更し、次のコマンドを実行する。

```sh
./gradlew :app:dependencies --configuration standardReleaseRuntimeClasspath --write-locks
./gradlew :app:dependencies --configuration trialReleaseRuntimeClasspath --write-locks
git diff -- app/gradle.lockfile gradle/libs.versions.toml
```

意図した差分、配布元の署名またはハッシュ、ライセンス・NOTICEと既知の脆弱性を調べる。確認済みの変更だけを `gradle/release-artifacts.sha256` と `app/src/main/assets/THIRD-PARTY.txt` に反映する。失敗時に自動で基準を作り直さない。両構成に差が生じる場合はそれぞれの基準と同梱表示に分離する。最後に `bash tools/ci.sh` を実行する。
