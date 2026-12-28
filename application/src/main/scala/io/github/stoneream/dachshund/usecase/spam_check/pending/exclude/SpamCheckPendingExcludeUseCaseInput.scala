package io.github.stoneream.dachshund.usecase.spam_check.pending.exclude

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

final case class SpamCheckPendingExcludeUseCaseInput(
    now: BusinessDateTime,
    user: UserSessionContext.NormalUser,
    spamCheckId: Long
)
