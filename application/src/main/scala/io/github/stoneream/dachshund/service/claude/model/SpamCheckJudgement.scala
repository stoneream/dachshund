package io.github.stoneream.dachshund.service.claude.model

import io.github.stoneream.dachshund.model.SpamCheckVerdict

/**
 * @param modelCode 応答に含まれる、判定に使われたモデルの ID
 */
final case class SpamCheckJudgement(
    verdict: SpamCheckVerdict,
    shortReason: String,
    detailReason: String,
    modelCode: String,
    inputTokens: Long,
    outputTokens: Long
)
