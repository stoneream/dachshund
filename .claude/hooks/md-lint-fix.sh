#!/usr/bin/env bash
# Markdown を編集したら、textlint で自動修正し、残った指摘を Claude に返す
set -uo pipefail
source "$(dirname "$0")/lib.sh"

rel=$(target_markdown "$(hook_file_path)")
[[ -n "$rel" ]] || exit 0
# 設定(.textlintrc.json、.textlintignore)とルールは doc-lint に置いているため、doc-lint から実行する
cd "$CLAUDE_PROJECT_DIR/doc-lint" || exit 0

if [[ ! -x node_modules/.bin/textlint ]]; then
  echo "textlint が見つかりません。mise doc-install を実行してください" >&2
  exit 1
fi

# 自動で直せるものを直す
run node_modules/.bin/textlint --fix "../$rel" >/dev/null 2>&1

# 残った指摘があれば、終了コード 2 で Claude に返す
if ! out=$(run node_modules/.bin/textlint "../$rel" 2>&1); then
  printf 'textlint の指摘が残っています(%s)。ルールを無効化せず、言い換えで直してください。\n%s\n' "$rel" "$out" >&2
  exit 2
fi
