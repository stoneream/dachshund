---
title: Docker image の公開と取得
---

## 目的

この文書は、Dachshund の server / daemon の Docker イメージをリリースする手順と、その設計判断を記す。

runtime の環境変数は [環境変数](環境変数.md) を参照する。

## ベースイメージ

意図しない変更を防ぎ、変更の履歴を Git に残すため、ベースイメージは digest で固定する。

CI はイメージをビルドしない。
Dependabot が作るベースイメージの更新 PR は、マージする前に手元でイメージをビルドし、起動を確認する。

## リリース

GitHub Actions の `Release` ワークフローを手動で実行する。

Git tag、Docker image tag、GitHub release draft の tag には同じ番号を使う。
これは、あとから「どのコミットから、どの Docker イメージとリリースが作られたか」を同じ名前で追跡できるようにするためである。

server では、同じ番号を CSS / JavaScript の参照 URL にも付ける。
これは、ブラウザが前回リリースの CSS / JavaScript を使い続けることを防ぐためである。

### 失敗したリリースの再試行

`release` ジョブが一時的な障害で失敗した場合は、失敗した実行の画面で「Re-run failed jobs」を選ぶ。
「Re-run all jobs」を選ぶと、番号が余分に進む。

コードやワークフローの修正が必要な場合は、修正を取り込んでから `patch` で新しくリリースする。
再実行では元のコミットが使われ、修正が反映されないためである。
失敗したリリースが `minor` や `major` でも、Git tag は残っているため `patch` を選ぶ。
