-- Spotify Web API の仕様で非推奨となり、spotify-web-api-java 10.0.0 で取得できなくなった項目のカラムコメントを更新する。
-- カラムは既存データを残すため削除しない。
ALTER TABLE artist_release
  MODIFY COLUMN album_group VARCHAR(255) NULL COMMENT 'Spotify album_group(Spotify Web API で非推奨となり取得を停止したため、停止後に登録した行は NULL)',
  MODIFY COLUMN available_markets_json JSON NULL COMMENT 'Spotify提供国一覧JSON(Spotify Web API で非推奨となり取得を停止したため、停止後に登録した行は NULL)',
  MODIFY COLUMN popularity INT NULL COMMENT 'Spotify人気度(Spotify Web API で非推奨となり取得を停止したため、停止後に登録した行は NULL)';

ALTER TABLE release_track
  MODIFY COLUMN linked_from_spotify_track_code VARCHAR(255) NULL COMMENT '置換元SpotifyトラックID(Spotify Web API で非推奨となり取得を停止したため、停止後に登録した行は NULL)',
  MODIFY COLUMN linked_from_spotify_track_uri VARCHAR(255) NULL COMMENT '置換元SpotifyトラックURI(Spotify Web API で非推奨となり取得を停止したため、停止後に登録した行は NULL)',
  MODIFY COLUMN available_markets_json JSON NULL COMMENT 'Spotify提供国一覧JSON(Spotify Web API で非推奨となり取得を停止したため、停止後に登録した行は NULL)';
