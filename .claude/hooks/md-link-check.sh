#!/usr/bin/env bash
# Markdown を編集したら、lychee でリンク切れを確認し、見つかれば Claude に返す
set -uo pipefail
source "$(dirname "$0")/lib.sh"

rel=$(target_markdown "$(hook_file_path)")
[[ -n "$rel" ]] || exit 0
cd "$CLAUDE_PROJECT_DIR" || exit 0

if ! run lychee --version >/dev/null 2>&1; then
  echo "lychee が見つかりません。mise install を実行してください" >&2
  exit 1
fi

# 設定は doc-lint/lychee.toml を使う。フックの制限時間に収まるよう、待ち時間を短くする
if ! out=$(run lychee --config doc-lint/lychee.toml --no-progress --timeout 10 --max-retries 1 "$rel" 2>&1); then
  printf 'リンク切れがあります(%s)。リンク先を直してください。\n%s\n' "$rel" "$out" >&2
  exit 2
fi
