package io.github.stoneream.dachshund.usecase.spam_check.pending.show

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

final case class SpamCheckPendingShowUseCaseInput(
    now: BusinessDateTime,
    user: UserSessionContext.NormalUser,
    successMessage: Option[String],
    errorMessage: Option[String]
)
