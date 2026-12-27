---
title: Docker image の公開と取得
---

## 目的

この文書は、Dachshund の server / daemon を Dockerイメージ としてビルドする手順を記す。
Dockerイメージは sbt-native-packager の Docker 設定と GitHub Actions の `Release` ワークフローとする。

## イメージについて

server と daemon は別イメージとして扱う。

| module | image | port |
| --- | --- | --- |
| `server` | `ghcr.io/stoneream/dachshund-server:<tag>` | `9000` |
| `daemon` | `ghcr.io/stoneream/dachshund-daemon:<tag>` | なし |

runtime の環境変数は [環境変数](環境変数.md) を参照する。

### ベースイメージ

server と daemon のベースイメージは、`docker/base-image/Dockerfile` の `FROM` 行で digest を指定して固定する。
`build.sbt` はこの行を読み、`dockerBaseImage` に設定する。
これは、意図しないベースイメージの変更を防ぎ、変更の履歴を Git に残すためである。

Dependabot は週に 1 回、Java 21 の範囲で digest を更新する PR を作る。
CI はイメージをビルドしないため、PR をマージする前に手元でイメージをビルドし、起動を確認する。
マージした内容は、次のリリースから反映される。

タグは `21` とし、`21.0.13.1` のような詳細なタグは使わない。
Dependabot がタグの番号を比較するときに、古い版を新しいと判定することがあるためである。

Java のメジャーバージョンを上げる PR は作られない。
上げる場合は、`.mise.toml` や `build.sbt` の Java のバージョンと揃えて手動で変更する。

## リリース

GHCR への publish は GitHub Actions の `Release` workflow を実行する。

手動実行時は、番号を上げる位置を `bump` で選ぶ。
ワークフローは、既存の `vMAJOR.MINOR.PATCH` 形式の Git tag のうち最も大きい番号を基準に、次の `tag` を決める。

| `bump` | 採番 | `v1.2.3` の次 |
| --- | --- | --- |
| `patch`（初期値） | PATCH を 1 増やす | `v1.2.4` |
| `minor` | MINOR を 1 増やし、PATCH を 0 にする | `v1.3.0` |
| `major` | MAJOR を 1 増やし、MINOR と PATCH を 0 にする | `v2.0.0` |

prerelease 付きの `tag` はこのワークフローでは作成できず、既存のものがあっても採番の基準にしない。

release ワークフローでは、採番した `tag` を Git tag、Docker image tag、GitHub release draft の tag として使う。
これは、あとから「どのコミットから、どの Dockerイメージとリリースが作られたか」を同じ名前で追跡できるようにするためである。

また、server image では同じ `tag` が CSS / JavaScript の参照 URL に付く version query にも使われる。  
静的アセットの URL が変わり、ブラウザが前回リリースの CSS / JavaScript を使い続けることを防ぐ。

### 失敗したリリースの再試行

ワークフローは、採番と Git tag の作成をする `tag` ジョブと、イメージの publish と GitHub release draft の作成をする `release` ジョブに分かれている。

`release` ジョブが一時的な障害で失敗した場合は、失敗した実行の画面で「Re-run failed jobs」を選ぶ。
`tag` ジョブは再実行されず、同じ `tag` と同じコミットで publish からやり直す。
「Re-run all jobs」を選ぶと `tag` ジョブも再実行され、番号が余分に進む。

コードやワークフローの修正が必要な場合は、修正を取り込んでから `patch` で新しくリリースする。
再実行では元のコミットが使われ、修正が反映されないためである。
失敗したリリースが `minor` や `major` でも、Git tag は残っているため `patch` を選ぶ。
