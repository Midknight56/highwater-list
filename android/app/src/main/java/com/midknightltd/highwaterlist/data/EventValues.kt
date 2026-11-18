package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.hybridkit.ai.RunRecord
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The values an event's parameter may take, from the shared events table. */
private fun allowed(event: String, param: String): Set<String> =
    Shared.json("tables/events.json")[event]?.jsonObject?.get(param)?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()

/** A reason as the events table names it, or "unknown". Free text never reaches telemetry. */
internal fun reasonValue(event: String, raw: String?): String =
    if (raw != null && raw in allowed(event, "reason")) raw else "unknown"

/** A model answer the checks refused (check_reject). */
internal fun Core.logReject(r: RunRecord) {
    val reason = r.rejectReason ?: return
    telemetry.log("check_reject", mapOf("feature" to featureCode(r.feature), "reason" to reasonValue("check_reject", reason)))
}

/**
 * What the screen shows for a result that did not come back: the cloud wait line (wait_cloud_shown) for a spent quota,
 * and the error line (error_shown) for no signal, a spent quota, failed checks or a refusal.
 */
internal fun Core.logWhy(feature: String, why: Why?) {
    if (why == Why.QUOTA) telemetry.log("wait_cloud_shown", mapOf("feature" to feature))
    val code = when (why) {
        Why.OFFLINE -> "offline"
        Why.QUOTA -> "http_429"
        Why.CHECKS -> "check_failed"
        Why.REFUSED -> "unknown"
        else -> return
    }
    telemetry.log("error_shown", mapOf("code" to code))
}
