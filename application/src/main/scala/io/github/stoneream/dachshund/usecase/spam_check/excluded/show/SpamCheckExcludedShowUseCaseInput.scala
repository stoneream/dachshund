package io.github.stoneream.dachshund.usecase.spam_check.excluded.show

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

final case class SpamCheckExcludedShowUseCaseInput(
    now: BusinessDateTime,
    user: UserSessionContext.NormalUser,
    successMessage: Option[String],
    errorMessage: Option[String]
)
