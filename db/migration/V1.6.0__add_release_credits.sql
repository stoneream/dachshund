-- リリースと曲に付いたアーティスト名義を保存する。
-- 追加前に保存したリリースと曲には行がない。
CREATE TABLE artist_release_credit (
  id SERIAL PRIMARY KEY,
  artist_release_id BIGINT UNSIGNED NOT NULL COMMENT 'アーティストリリースID',
  credit_order INT NOT NULL COMMENT '名義の並び順(1始まり)',
  spotify_artist_code VARCHAR(255) NOT NULL COMMENT 'SpotifyアーティストID',
  artist_name VARCHAR(512) NOT NULL DEFAULT '' COMMENT 'アーティスト名',
  created_at DATETIME NOT NULL COMMENT '作成日時',
  updated_at DATETIME NOT NULL COMMENT '更新日時',
  deleted_at DATETIME NULL COMMENT '削除日時',
  created_user VARCHAR(255) NOT NULL COMMENT '作成者',
  updated_user VARCHAR(255) NOT NULL COMMENT '更新者',
  deleted_user VARCHAR(255) NOT NULL DEFAULT '' COMMENT '削除者',
  deleted BIGINT NOT NULL DEFAULT 0 COMMENT '論理削除フラグ(0=有効、1=無効)',
  lock_version BIGINT NOT NULL DEFAULT 0 COMMENT '楽観ロックバージョン'
) COMMENT='アーティストリリース名義'
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE release_track_credit (
  id SERIAL PRIMARY KEY,
  release_track_id BIGINT UNSIGNED NOT NULL COMMENT 'リリーストラックID',
  credit_order INT NOT NULL COMMENT '名義の並び順(1始まり)',
  spotify_artist_code VARCHAR(255) NOT NULL COMMENT 'SpotifyアーティストID',
  artist_name VARCHAR(512) NOT NULL DEFAULT '' COMMENT 'アーティスト名',
  created_at DATETIME NOT NULL COMMENT '作成日時',
  updated_at DATETIME NOT NULL COMMENT '更新日時',
  deleted_at DATETIME NULL COMMENT '削除日時',
  created_user VARCHAR(255) NOT NULL COMMENT '作成者',
  updated_user VARCHAR(255) NOT NULL COMMENT '更新者',
  deleted_user VARCHAR(255) NOT NULL DEFAULT '' COMMENT '削除者',
  deleted BIGINT NOT NULL DEFAULT 0 COMMENT '論理削除フラグ(0=有効、1=無効)',
  lock_version BIGINT NOT NULL DEFAULT 0 COMMENT '楽観ロックバージョン'
) COMMENT='リリーストラック名義'
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE artist_release_credit
  ADD CONSTRAINT fk_artist_release_credit_artist_release_id
  FOREIGN KEY (artist_release_id) REFERENCES artist_release (id);

ALTER TABLE release_track_credit
  ADD CONSTRAINT fk_release_track_credit_release_track_id
  FOREIGN KEY (release_track_id) REFERENCES release_track (id);

CREATE UNIQUE INDEX uq_artist_release_credit_release_order
  ON artist_release_credit (artist_release_id, credit_order);

CREATE INDEX idx_artist_release_credit_artist
  ON artist_release_credit (spotify_artist_code, deleted);

CREATE UNIQUE INDEX uq_release_track_credit_track_order
  ON release_track_credit (release_track_id, credit_order);

CREATE INDEX idx_release_track_credit_artist
  ON release_track_credit (spotify_artist_code, deleted);
