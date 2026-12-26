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
| lifecycle-viewmodel-compose | 2.9.0 | |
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
