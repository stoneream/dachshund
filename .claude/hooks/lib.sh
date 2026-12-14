#!/usr/bin/env bash
# Claude Code のフックから読み込む共通処理

# フックの入力(標準入力の JSON)から、編集したファイルのパスを取り出す
hook_file_path() {
  local input
  input=$(cat)
  if command -v jq >/dev/null 2>&1; then
    printf '%s' "$input" | jq -r '.tool_input.file_path // empty'
  else
    printf '%s' "$input" | python3 -c 'import json, sys; print(json.load(sys.stdin).get("tool_input", {}).get("file_path", ""))'
  fi
}

# チェック対象の Markdown なら、プロジェクトからの相対パスを出力する。対象外なら何も出力しない
# 対象外の範囲は doc-lint/.textlintignore と doc-lint/lychee.toml に合わせる
target_markdown() {
  local file="$1" rel
  [[ "$file" == *.md ]] || return 0
  rel="${file#"$CLAUDE_PROJECT_DIR"/}"
  # プロジェクト外のファイル、依存パッケージ、ビルド生成物、取り込んだスキル、tbls の生成物は対象外
  [[ "$rel" == /* ]] && return 0
  case "$rel" in
    node_modules/* | */node_modules/* | target/* | */target/* | .agents/* | tbls/schema/*) return 0 ;;
  esac
  printf '%s' "$rel"
}

# mise があれば、.mise.toml のツール(Node.js、lychee)を使って実行する
# 足りないツールのインストールはしない(フックの制限時間を超えないように)
run() {
  if command -v mise >/dev/null 2>&1; then
    MISE_EXEC_AUTO_INSTALL=false mise exec -- "$@"
  else
    "$@"
  fi
}
