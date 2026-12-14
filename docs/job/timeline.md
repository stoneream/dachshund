---
title: ジョブのタイムライン
---

## 概要

新着リリースがユーザーの playlist に追加されるまでに、どのジョブがどの順番で、どれくらいの間隔で動くかをまとめる。
各ジョブの処理内容は個別のドキュメント、共通の実行方式は [README](README.md) を参照する。
間隔と件数は `daemon/src/main/resources/application.conf` の既定値である。

## 流れ

1 日は日本時間 0:00 に始まり、フォロー中アーティストとリリースの同期は 1 日 1 回行われる。
各ジョブは前のジョブの結果を自分の次回実行で拾うため、矢印ごとに最大で次のジョブの実行間隔分の待ちが生じる。

```mermaid
flowchart TD
    start([0:00 日付切り替え])
    FQ["followed-artists-sync-queue<br/>フォロー同期を予約"]
    FS["followed-artists-sync<br/>フォロー中アーティストを取得"]
    AQ["artist-release-sync-queue<br/>リリース同期を予約"]
    AS["artist-releases-sync<br/>リリースを取得"]
    EV["user-new-release-events-sync<br/>新着リリースを判定"]
    ND["user-new-release-notification-delivery-queue<br/>playlist に追加"]

    start -.->|1m| FQ
    FQ -.->|1h| FS
    FS -.->|1m| AQ
    start -->|1m| AQ
    AQ -->|1m| AS
    AS -->|1m| EV
    EV -->|1m| ND
```

実線は、すでにフォローしているアーティストのリリースが通る経路である。
0:00 以降、1 分間隔のジョブを順に経て playlist に追加される。

点線は、新しくフォローしたアーティストを取り込む経路である。
1 時間間隔の `followed-artists-sync` を経由するため、実線の経路より時間がかかる。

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
