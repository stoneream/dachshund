# dachshund

## 概要

Dachshund は、Spotify でフォローしているアーティストの新着リリース情報を Web で閲覧するためのアプリケーションである。

<img width="50%" alt="image" src="https://github.com/user-attachments/assets/28380438-228b-4e29-adb9-ad82be68efe7" />

その他の機能は以下のとおり。

- 新着リリースをプレイリストに自動的に追加する
- ジョブの処理状態を確認できる
- 楽曲の検索
- 楽曲の詳細情報の取得

## ドキュメント

`docs` 以下の各ディレクトリの責務は次の通り。

| ディレクトリ | 責務 |
| --- | --- |
| `blog` | 現況の仕様および開発における意思決定を置く。 |
| `discussion` | 新規機能開発や改修に関する方針、検討中の論点、意思決定前の議論を置く。 |
| `job` | daemon で実行されるジョブの概要や実行方式を置く。 |
| `web` | server で公開される Web endpoint の概要を置く。 |

## DAXくん

<img width="50%" alt="image" src="docs/DAX.png" />
