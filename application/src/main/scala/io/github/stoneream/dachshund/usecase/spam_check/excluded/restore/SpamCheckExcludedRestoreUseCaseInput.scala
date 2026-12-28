package io.github.stoneream.dachshund.usecase.spam_check.excluded.restore

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

final case class SpamCheckExcludedRestoreUseCaseInput(
    now: BusinessDateTime,
    user: UserSessionContext.NormalUser,
    spamCheckId: Long
)
