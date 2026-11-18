package com.midknightltd.highwaterlist

import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.checkLineAnswer
import com.midknightltd.highwaterlist.data.linePrompt
import com.midknightltd.highwaterlist.data.lineSchema
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.proof.BatchProof
import com.midknightltd.hybridkit.proof.ProofResult
import com.midknightltd.hybridkit.proof.ProofRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Spec PA7: 20 F2_line calls in a row on the phone, one CSV row each. Each prompt is Highwater's own filled F2 prompt
 * (linePrompt) sent through the app's real router with the app's schema, and each answer goes through the app's own
 * checks (full shared schema, then checkF2), so the CSV also says whether the answer made a valid row: the kit columns
 * plus parse_ok and fields. Build and run: android/kit/proof.gradle. Arguments (`-e name value`):
 * - `side`: `device` (default, pinned to the on device model) or `any` (the feature's own mode).
 * - `limit`: only the first N rows.
 * - `fake_answer`: skip the model and check this answer text instead (proves the parse columns on a phone or emulator
 *   with no model); its rows say source FAKE.
 * Output: logcat tag BatchProof, the am instrument output, and files/proof/highwater-pa7.csv.
 */
@RunWith(AndroidJUnit4::class)
class BatchProofTest {
    @Test fun batch() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        ActivityScenario.launch(MainActivity::class.java).use {
            val app = inst.targetContext.applicationContext as HighwaterListApp
            var core = app.core
            while (core == null) { delay(200); core = app.core }
            var rows = (1..20).map { ProofRow("pa7-%02d".format(it), FeatureIds.F2, "55 inch tv, 3 years old, living room") }
            args.getString("limit")?.toIntOrNull()?.let { rows = rows.take(it) }
            val out = LineProof.run(inst, args, core, rows)
            if (args.getString("fake_answer") != null) assertEquals(rows.size, out.size)
        }
        Unit
    }
}

/** One CSV row: the kit's columns, then whether the answer passed the app's checks and the fields of the rows it kept. */
data class LineProofRow(val base: ProofResult, val parseOk: Boolean, val fields: String, val parseError: String)

object LineProof {
    const val HEADER = BatchProof.HEADER + ",parse_ok,fields,parse_error"

    suspend fun run(inst: Instrumentation, args: Bundle, core: Core, rows: List<ProofRow>): List<LineProofRow> {
        val fake = args.getString("fake_answer")
        val force = if (args.getString("side") == "any") null else Side.DEVICE
        if (fake == null) {
            val readyBy = System.currentTimeMillis() + 30_000
            while (!core.gate.isReady && System.currentTimeMillis() < readyBy) delay(500)
        }
        status(inst, "LineProof: ${rows.size} rows, side ${force ?: "ANY"}, fake ${fake != null}, model ready ${core.gate.isReady}\n")
        val results = rows.map { row ->
            val started = System.currentTimeMillis()
            val mode = force?.name ?: core.router.feature(row.feature).mode.name
            val r = if (fake != null) {
                val c = core.checkLineAnswer(row.input, fake)
                LineProofRow(ProofResult(row.id, mode, "FAKE", "fake", System.currentTimeMillis() - started, true, ""), c.parseOk, c.fields, c.why)
            } else {
                val res = runCatching { core.router.obj(row.feature, KitPrompt(core.linePrompt(row.input)), lineSchema, force) }
                val ms = { System.currentTimeMillis() - started }
                when (val v = res.getOrNull()) {
                    is RunResult.Ok -> {
                        val reply = v.reply
                        val model = if (reply.side == Side.DEVICE) reply.deviceModelName else reply.cloudModel
                        val c = core.checkLineAnswer(row.input, reply.text, reply.value)
                        LineProofRow(ProofResult(row.id, mode, reply.side.name, model.orEmpty(), ms(), true, ""), c.parseOk, c.fields, c.why)
                    }
                    is RunResult.Failed -> LineProofRow(ProofResult(row.id, mode, "NONE", v.triedModels.joinToString("|"), ms(), false,
                        "${v.failure.kind.name}: ${v.failure.message}"), false, "", "no answer")
                    null -> LineProofRow(ProofResult(row.id, mode, "NONE", "", ms(), false,
                        "${res.exceptionOrNull()!!::class.simpleName}: ${res.exceptionOrNull()!!.message}"), false, "", "no answer")
                }
            }
            val line = csvLine(r)
            Log.i(TAG, line)
            status(inst, line + "\n")
            r
        }
        val csv = buildString { append(HEADER).append('\n'); results.forEach { append(csvLine(it)).append('\n') } }
        val dir = File(inst.targetContext.getExternalFilesDir(null), "proof").also { it.mkdirs() }
        val file = File(dir, "highwater-pa7.csv").also { it.writeText(csv) }
        status(inst, "LineProof: ${results.size} rows, ${results.count { it.base.ok }} answered, ${results.count { it.parseOk }} parse_ok, " +
            "${results.count { it.base.source == "DEVICE" }} on the device. File $file\n$csv")
        return results
    }

    fun csvLine(r: LineProofRow): String =
        BatchProof.csvLine(r.base) + "," + listOf(r.parseOk.toString(), r.fields, r.parseError.take(200)).joinToString(",") { cell(it) }

    private fun cell(v: String): String {
        val flat = v.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        return if (flat.any { it == ',' || it == '"' } || flat != v) "\"" + flat.replace("\"", "\"\"") + "\"" else flat
    }

    private const val TAG = "BatchProof"

    private fun status(inst: Instrumentation, text: String) {
        inst.sendStatus(2, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, text) })
    }
}
