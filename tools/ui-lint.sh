#!/usr/bin/env bash
# 指示書 §11.2 の機械チェック。ui/ 配下にトークン以外の数値・色・tween・Toast が現れたら失敗する。
# CI と pre-commit から呼ぶ。引数なしでリポジトリのルートから実行する。
# grep の終了状態を区別する: 0 = 一致あり（違反）、1 = 一致なし（合格）、2 以上 = 検査自体の失敗（失敗扱い）。
set -uo pipefail
cd -- "$(dirname -- "$0")/.."
ui=app/src/main/java/app/rinmado/palette/ui
theme="$ui/theme"
fail=0

[[ -d "$ui" ]] || { echo "ui-lint: 対象ディレクトリがありません: $ui" >&2; exit 2; }
[[ -f "$theme/Tokens.kt" && -f "$theme/Theme.kt" && -f "$theme/Motion.kt" ]] || { echo "ui-lint: theme/ の基本ファイルが欠けています" >&2; exit 2; }

# check <説明> <除外ファイル（空なら無し）> <grep -E パターン>
check() {
    local title=$1 exclude=$2 pattern=$3 out status
    out=$(grep -rnE "$pattern" "$ui" --include='*.kt' 2>&1); status=$?
    if [[ $status -ge 2 ]]; then
        printf '\n[ERROR] %s: grep が失敗しました\n%s\n' "$title" "$out"; fail=2; return
    fi
    if [[ -n "$exclude" ]]; then
        out=$(printf '%s\n' "$out" | grep -v "^$exclude:" || true)
    fi
    if [[ -n "$out" ]]; then
        printf '\n[NG] %s\n%s\n' "$title" "$out"; [[ $fail -eq 0 ]] && fail=1
    fi
}

# 1. 直書きの dp / sp（Tokens.kt 以外）
check "トークン以外の dp/sp 直書き（Tokens.kt に定義して使う）" "$theme/Tokens.kt" \
    '\b[0-9]+(\.[0-9]+)?\.(dp|sp)\b'

# 2. 直書きの色。Theme.kt のブランド配色定義だけを除外。scrim も colorScheme.scrim を使うため例外なし
check "Color(0x...) / Color.White 等の直書き（MaterialTheme.colorScheme のロールを使う）" "$theme/Theme.kt" \
    'Color\(0x|Color\.(White|Black|Red|Blue|Green|Gray|LightGray|DarkGray|Yellow|Cyan|Magenta|Transparent)\b'

check "Color の引数指定と色生成" "$theme/Theme.kt" \
    'Color\([[:space:]]*(red[[:space:]]*=|[0-9]+[fF]?[[:space:]]*,)|Color\.(hsl|hsv)\('
check "Dp の直接生成" "$theme/Tokens.kt" '(^|[^[:alnum:]_])Dp\([[:space:]]*[0-9]'
check "バネ定数の直書き" "$theme/Motion.kt" 'spring[^()]*\([^)]*(stiffness|dampingRatio)[[:space:]]*=[[:space:]]*[0-9]'

# 3. 直書きの tween / 時間（型引数付きと durationMillis = 数値 を含む）
check "tween(数値) の直書き（Motion.kt の Duration / Ease / motionTween を使う）" "$theme/Motion.kt" \
    'tween(<[^>]*>)?\([0-9]|durationMillis *= *[0-9]'

# 4. Toast
check "Toast の使用（InlineMessage / Snackbar を使う。§3-3）" "" 'Toast\.'

# 5. ログ出力。§4.3-10: 通知の本文をログに出さない。ui/ 全体で Log.d/v/i を禁止、通知処理 では Log. 自体を禁止
check "Log.d/v/i の使用（ui/ ではログを出さない。§4.3-10）" "" 'Log\.[dvi]\('
# Notification handling spans both Compose components and Java service code.
if [[ -d "$ui" ]]; then
    out=$(grep -rnE 'Log[.][a-zA-Z]+[[:space:]]*\(' "$ui/.." --include='Notice*.kt' --include='Notice*.java' 2>&1); status=$?
    if [[ $status -ge 2 ]]; then printf '\n[ERROR] 通知処理のログ検査で grep が失敗\n%s\n' "$out"; fail=2
    elif [[ -n "$out" ]]; then printf '\n[NG] 通知処理 での Log. 使用（通知本文の漏えい経路。§4.3-10）\n%s\n' "$out"; [[ $fail -eq 0 ]] && fail=1; fi
fi

# 6. 影（elevation shadow）。§6.5 で禁止
check "shadow / elevation の直接指定（面の階層は surfaceContainer の色差で表す。§6.5）" "" \
    'Modifier\.shadow\(|shadowElevation *= *[1-9]|tonalElevation *= *[1-9]'

case $fail in
    0) echo "ui-lint: OK"; exit 0 ;;
    1) exit 1 ;;
    *) echo "ui-lint: 検査自体が失敗しました" >&2; exit 2 ;;
esac
