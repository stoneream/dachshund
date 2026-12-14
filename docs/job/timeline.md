---
title: ジョブのタイムライン
---

## 概要

新着リリースがユーザーの playlist に追加されるまでに、どのジョブがどの順番で、どれくらいの間隔で動くかをまとめる。
各ジョブの処理内容は個別のドキュメント、共通の実行方式は [README](README.md) を参照する。
間隔と件数は `daemon/src/main/resources/application.conf` の既定値である。

## 流れ

各ジョブは、処理対象を DB から拾って処理し、決まった間隔だけ待つ、というループを繰り返している。

```mermaid
flowchart LR
    boot([daemon 起動]) --> run["処理対象を DB から拾って処理"]
    run --> wait["間隔だけ待つ"]
    wait --> run
```

ジョブ同士は直接呼び合わず、前のジョブが DB に残した結果を次のジョブが自分のループで拾う。
そのため、結果が次のジョブに渡るたびに、最大で次のジョブの間隔（`↻`）分の待ちが生じる。

```mermaid
flowchart TD
    day([日本時間 0:00 に日付が変わる])
    FQ["followed-artists-sync-queue<br/>フォロー同期を予約<br/>↻ 1m"]
    FS["followed-artists-sync<br/>フォロー中アーティストを取得<br/>↻ 1h"]
    AQ["artist-release-sync-queue<br/>リリース同期を予約<br/>↻ 1m"]
    AS["artist-releases-sync<br/>リリースを取得<br/>↻ 1m"]
    EV["user-new-release-events-sync<br/>新着リリースを判定<br/>↻ 1m"]
    ND["user-new-release-notification-delivery-queue<br/>playlist に追加<br/>↻ 1m"]

    day -.->|当日分| FQ
    day -.->|当日分| AQ
    FQ --> FS
    FS -->|新しいフォロー| AQ
    AQ --> AS --> EV --> ND
```

1 日は日本時間 0:00 に始まり、フォロー中アーティストとリリースの同期はそれぞれ 1 日 1 回行われる。
すでにフォローしているアーティストのリリースは、0:00 以降に 1 分間隔のループを順に経て playlist に追加される。
新しくフォローしたアーティストは 1 時間間隔の `followed-artists-sync` を経由するため、取り込まれるまでに時間がかかる。

## ジョブ一覧

| ジョブ | 間隔 | 1 回の処理量 |
| --- | --- | --- |
| `followed-artists-sync-queue` | 1m | 全ユーザー |
| `followed-artists-sync` | 1h | 25 ユーザー |
| `artist-release-sync-queue` | 1m | 全アーティスト |
| `artist-releases-sync` | 1m | 50 アーティスト（各 1 ページ・10 件） |
| `user-new-release-events-sync` | 1m | 500 件 |
| `user-new-release-notification-delivery-queue` | 1m | 25 件 |
| `spotify-access-token-refresh` | 30m | 50 件 |

`spotify-access-token-refresh` は上の流れとは独立して動き、順番に影響しない。

## 遅れやすいケース

- ユーザーが 25 人を超えると、全員のフォロー同期が終わるまで数時間かかる。
- その日のフォロー同期が終わったあとに新しくフォローしたアーティストは、翌日まで取り込まれない。
- リリースが多いアーティストは 1 分に 1 ページずつしか取得されず、全アーティストの 1 ページ目を取り終えたあとに 2 ページ目以降が進む。
- Spotify API が rate limit を返すと、そのバッチの残りは延期される。詳細は [Spotify Web API のリクエスト制御](<../blog/Spotify Web API のリクエスト制御.md>) を参照する。

## 補足

新着として扱うのは、過去 30 日以内に発売されたリリースだけである。

daemon 起動直後は全ジョブが同時に動くため順番は保証されないが、後続のジョブは次回以降の実行で追いつく。
