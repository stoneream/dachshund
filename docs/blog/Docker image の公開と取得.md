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

server と daemon のベースイメージは、`build.sbt` の `dockerBaseImage` でタグと digest を指定して固定する。
これは、同じコミットを再ビルドしたときにベースイメージが変わることを防ぐためである。

固定したベースイメージは自動では更新されない。
Dependabot は `build.sbt` 内のイメージ指定を更新しないため、JDK や OS パッケージの脆弱性修正を取り込むときは手動で更新する。

次のコマンドで新しいタグの digest を確認し、`dockerBaseImage` のタグと digest を両方書き換える。
digest には、プラットフォーム別の値ではなく先頭に表示される `Digest` を使う。

```bash
docker buildx imagetools inspect azul/zulu-openjdk:<tag>
```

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

Git tag はイメージのビルド前に push する。
そのため、途中で失敗したリリースの Git tag は残り、再試行すると次の番号になる。
Git tag の push 後に失敗した `minor` または `major` のリリースを再試行する場合は、`patch` を選ぶ。
同じ `bump` を選ぶと、`v2.0.0` の失敗後に `v3.0.0` が採番されるように、番号が余分に進む。
