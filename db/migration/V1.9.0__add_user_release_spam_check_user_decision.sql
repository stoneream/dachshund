-- 保留中画面でユーザーが選んだ扱いを保存する。
ALTER TABLE user_release_spam_check
  ADD COLUMN user_decision VARCHAR(255) NULL COMMENT 'ユーザーの判断(ADD_TO_PLAYLIST, EXCLUDE)。判断していない場合はNULL' AFTER judged_at,
  ADD COLUMN user_decided_at DATETIME NULL COMMENT 'ユーザーが判断した日時' AFTER user_decision;
