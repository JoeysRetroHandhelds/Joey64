package com.joeysretro.joey64
import android.app.Activity
import android.os.Bundle
import com.joeysretro.joey64.reports.*
import java.io.File
import org.json.JSONObject
import kotlinx.coroutines.runBlocking
// Included only by probe.gradle. The shell launches each step in a fresh test process.
class CrashProbeActivity: Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val step = intent.getIntExtra("step",0)
        if (packageName != "com.joeysretro.joey64.probe544" || step !in 1..10) { finish(); return }
        LogFiles.start(this,intent)
        Thread {
            val c = applicationContext
            val result = try {
                check(checkSelfPermission("android.permission.INTERNET") != 0)
                val root = ReportFiles.dir(c)
                val pending = File(root,"pending")
                val crashes = File(root,"crashes")
                val receipt = File(filesDir,"expected")
                when(step) {
                    1, 5, 7, 9 -> {
                        ReportPrefs.setOn(c,false)
                        ReportPrefs.setOn(c,true)
                        ReportPrefs.setLastSentDay(c, ReportSender.today())
                        File(filesDir,"dev_reports_base").writeText("http://127.0.0.1:1")
                        Thread.sleep(100)
                        val pid = android.os.Process.myPid()
                        val id = SessionLogs.newId()
                        val fields = JSONObject().put("md5","a".repeat(32)).put("eventId",id)
                            .put("pid",pid).put("process",packageName).put("logName",LogFiles.session)
                            .put("gpu","Adreno 722").put("driver","system")
                        val t = SessionTracker(File(ReportFiles.open(c),"$pid-$id.json"),pending,fields)
                        t.foreground()
                        t.action("shader")
                        check(CrashEvidence.pending(ReportFiles.open(c)).size == 1)
                        receipt.writeText(id)
                        when (step) {
                            5 -> "ready to throw"
                            7 -> {
                                System.loadLibrary("offlineprobe")
                                "ready to abort"
                            }
                            9 -> "ready to hang"
                            else -> "seeded"
                        }
                    }
                    2 -> {
                        File(root,"java-crash-999999.txt").writeText("java.lang.IllegalArgumentException: /storage/test/private.z64\n  at test.Game.fail(Game.kt:12)")
                        check(runBlocking { ReportSender.maybeSend(c) } == null)
                        val session = CrashEvidence.pending(pending).single().second
                        check(session.getString("eventId") == receipt.readText())
                        val d = session.getJSONObject("diagnostics")
                        check(d.getString("action") == "shader")
                        val event = CrashEvidence.pending(crashes).single().second
                        check(!event.has("sessionId") && event.toString().contains("Game.kt") && !event.toString().contains("private"))
                        receipt.writeText(event.getString("eventId"))
                        "throttle exit="+d.getString("exit")+" matched="+d.getBoolean("exitMatched")+" sanitized"
                    }
                    6, 8, 10 -> {
                        if (step == 6) {
                            val raw = CrashEvidence.pending(File(root,"java")).single().second
                            val stack = raw.getString("stack")
                            check("IllegalStateException" in stack && "CrashProbeActivity.kt" in stack)
                            check("probeSensitive" !in stack && "/storage/" !in stack)
                        }
                        check(runBlocking { ReportSender.maybeSend(c) } == null)
                        val session = CrashEvidence.pending(pending).single().second
                        val event = CrashEvidence.pending(crashes).single().second
                        val id = receipt.readText()
                        check(session.getString("eventId") == id && event.getString("sessionId") == id)
                        check(event.getString("md5") == "a".repeat(32))
                        val d = session.getJSONObject("diagnostics")
                        check((d.getString("exit") == "crash" || (step == 10 && d.getString("exit") == "anr")) && d.getString("action") == "shader")
                        val diag = event.getJSONObject("diagnostics")
                        val label = if (step == 6) {
                            check(diag.getString("kind") == "java")
                            check("CrashProbeActivity.kt" in event.getString("summary"))
                            "java"
                        } else if (step == 10) {
                            // ANR: Android's own history and trace, the main thread's method locations only.
                            check(d.getString("exit") == "anr" || d.getString("exit") == "crash")
                            check(d.getBoolean("exitMatched") && diag.getString("kind") == "anr")
                            val summary = event.getString("summary")
                            check("not responding" in summary)
                            check("Cmd line" !in summary && "----- pid" !in summary && "probeHangDecoy" !in summary)
                            "anr exit=" + d.getString("exit") + " mainFrames=" + ("syntheticHang" in summary) +
                                " lines=" + summary.lines().size
                        } else {
                            check(d.getBoolean("exitMatched") && diag.getString("kind") == "native")
                            check("SIGABRT" in event.getString("summary") || "signal 6" in event.getString("summary"))
                            val frames = diag.getJSONArray("frames")
                            val rows = (0 until frames.length()).map { frames.getJSONObject(it) }
                            val probe = rows.first { it.getString("module") == "libofflineprobe.so" }
                            val expected = assets.open("offlineprobe.id").bufferedReader().use { it.readText().trim() }
                            check(expected.length == 40 && probe.getString("buildId") == expected)
                            val first = rows.first()
                            check("probe abort" in event.getString("summary"))
                            "native SIGABRT status=" + diag.optInt("status", -1) + " first=" + first.getString("module") + "+" + first.getString("pc") +
                                " probePc=" + probe.getString("pc") + " buildId=" + expected
                        }
                        check("probeSensitive" !in event.toString() && "probeSensitive" !in session.toString())
                        val log = File(root, "logs/" + session.getString("logId") + ".wait.gz")
                        java.util.zip.GZIPInputStream(log.inputStream()).bufferedReader().useLines { lines ->
                            check(lines.none { "probeSensitive" in it })
                        }
                        check(CrashEvidence.pending(File(root,"java")).isEmpty())
                        receipt.writeText(event.getString("eventId"))
                        label + " linked sanitized matched=" + d.getBoolean("exitMatched")
                    }
                    3 -> {
                        val outcome = runBlocking { ReportSender.maybeSend(c,true) }
                        check(outcome == ReportSender.Outcome.Failed)
                        check(CrashEvidence.pending(crashes).single().second.getString("eventId")==receipt.readText())
                        check(CrashEvidence.pending(pending).size==1)
                        "failed offline retained"
                    }
                    else -> {
                        ReportPrefs.setOn(c,false)
                        check(!root.exists())
                        check(runBlocking { ReportSender.maybeSend(c,true) } == null)
                        receipt.delete()
                        "optout cleared"
                    }
                }
            } catch(e:Throwable) { "FAIL "+e.javaClass.simpleName+" line "+e.stackTrace.firstOrNull { it.fileName=="CrashProbeActivity.kt" }?.lineNumber }
            File(filesDir,"step$step").writeText(result)
            android.util.Log.i("D544Probe",result)
            // Deliberately outside the test assertion handler. Use the normal app and OS handlers.
            if (step == 5 && result == "ready to throw") {
                Thread.sleep(800)
                syntheticCrash()
            }
            if (step == 9 && result == "ready to hang") {
                // A thread named like a private path: its name must not reach the report (only "main" is read).
                Thread({ Thread.sleep(120_000) }, "probeHangDecoy /storage/emulated/0/probeSensitive.z64").apply { isDaemon = true; start() }
                runOnUiThread { syntheticHang() }
                return@Thread
            }
            if (step == 7 && result == "ready to abort") {
                Thread.sleep(800)
                syntheticAbort()
            }
            runOnUiThread { finish() }
        }.start()
    }

    private external fun syntheticAbort()

    /** Blocks the main thread so input dispatch times out and Android records an ANR for this process. */
    private fun syntheticHang() { Thread.sleep(120_000) }

    private fun syntheticCrash(): Nothing =
        throw IllegalStateException("/storage/emulated/0/probeSensitive.z64")
}
