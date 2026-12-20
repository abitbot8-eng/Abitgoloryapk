package com.abitff.glorybots.runner

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Runs user projects in its own Android process (":runner"):
 *  - Python scripts run in the embedded interpreter. STOP kills this whole process, which is the only
 *    reliable way to stop arbitrary Python code, and every run starts in a clean interpreter.
 *  - Shell scripts/commands run as real child processes of this process (app sandbox, no root).
 * Everything printed here is real stdout/stderr of the job.
 */
class RunnerService : Service() {
    companion object {
        private const val CH = "abit_runner"
        private const val NOTIF_ID = 11
    }

    private val ui = Handler(Looper.getMainLooper())
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { handle(it); true })

    @Volatile private var client: Messenger? = null
    private val ring = ArrayList<Pair<Int, String>>()

    @Volatile private var state = "IDLE"
    @Volatile private var mainKind = ""
    @Volatile private var mainProc: Process? = null
    @Volatile private var bridge: PyBridge? = null
    @Volatile private var deadlineElapsed = 0L
    private val adhoc = CopyOnWriteArrayList<Process>()
    @Volatile private var alive = true
    private var lastCpu = 0L
    private var lastT = 0L

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Bot runner", NotificationManager.IMPORTANCE_LOW))
        Thread({ monitorLoop() }, "abit-monitor").apply { isDaemon = true }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notification.Builder(this, CH)
            .setContentTitle("ABIT FF GLORY BOTS")
            .setContentText("Runner process active")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
        startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        alive = false
        super.onDestroy()
    }

    // ------------------------------------------------------------------ messaging
    private fun send(what: Int, b: Bundle) {
        val c = client ?: return
        try {
            val m = Message.obtain(null, what)
            m.data = b
            c.send(m)
        } catch (_: Exception) {
            client = null
        }
    }

    private fun log(kind: Int, text: String) {
        synchronized(ring) {
            ring.add(kind to text)
            if (ring.size > 800) ring.removeAt(0)
        }
        send(RP.S_LOG, Bundle().apply { putInt("k", kind); putString("m", text) })
    }

    fun logFromJob(stream: Int, text: String) = log(stream, text)

    private fun setState(s: String, exit: Int = 0, msg: String = "") {
        state = s
        send(RP.S_STATE, Bundle().apply {
            putString("state", s); putInt("exit", exit); putString("msg", msg); putInt("pid", Process.myPid())
        })
    }

    private fun handle(m: Message) {
        val d = m.data
        when (m.what) {
            RP.C_REGISTER -> {
                client = m.replyTo
                val snap = synchronized(ring) { ArrayList(ring) }
                for ((k, t) in snap) send(RP.S_LOG, Bundle().apply { putInt("k", k); putString("m", t); putBoolean("replay", true) })
                setState(state)
            }
            RP.C_START -> startMain(
                d.getString("kind", "python"), d.getString("script", ""), d.getString("cmd", ""),
                d.getString("dir", ""), d.getString("args", "[]"), d.getString("env", "{}")
            )
            RP.C_SHELL -> startAdhoc(d.getString("cmd", ""), d.getString("dir", ""), d.getString("env", "{}"))
            RP.C_STDIN -> {
                val t = d.getString("text", "")
                if (state != "RUNNING") { log(RP.SYS, "No running job to receive input."); return }
                if (mainKind == "python") bridge?.pushStdin(t)
                else Thread {
                    try { mainProc?.outputStream?.let { it.write((t + "\n").toByteArray()); it.flush() } } catch (_: Exception) {}
                }.start()
            }
            RP.C_STOP -> stopMain("Stopped by user")
            RP.C_DEADLINE -> deadlineElapsed = d.getLong("t", 0L)
        }
    }

    // ------------------------------------------------------------------ jobs
    private fun envFrom(json: String, into: MutableMap<String, String>) {
        try {
            val o = JSONObject(json)
            for (k in o.keys()) into[k] = o.getString(k)
        } catch (_: Exception) {}
    }

    private fun startMain(kind: String, script: String, cmd: String, dir: String, argsJson: String, envJson: String) {
        if (state == "RUNNING" || state == "STARTING" || state == "STOPPING") {
            log(RP.FAIL, "A job is already running. Duplicate start blocked.")
            setState(state)
            return
        }
        mainKind = kind
        setState("STARTING")
        Thread({
            var exit = -1
            var msg = ""
            try {
                setState("RUNNING")
                exit = if (kind == "python") runPython(script, dir, argsJson, envJson) else runShell(cmd, File(dir), envJson, true)
                msg = if (exit == 0) "Process exited normally (code 0)" else "Process exited with code $exit"
            } catch (e: Throwable) {
                msg = "Failed to run: ${e.message ?: e.javaClass.simpleName}"
                log(RP.FAIL, msg)
            }
            log(if (exit == 0) RP.OK else RP.FAIL, msg)
            setState(if (exit == 0) "IDLE" else "FAILED", exit, msg)
            if (kind == "python") dieSoon() // fresh interpreter for every run
        }, "abit-job").start()
    }

    private fun runPython(script: String, dir: String, argsJson: String, envJson: String): Int {
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        val b = PyBridge(this)
        bridge = b
        val r = Python.getInstance().getModule("runner").callAttr("run_script", script, dir, argsJson, envJson, b)
        return r.toInt()
    }

    private fun runShell(cmd: String, dir: File, envJson: String, main: Boolean): Int {
        val pb = ProcessBuilder("/system/bin/sh", "-c", cmd).directory(dir)
        val env = pb.environment()
        env["HOME"] = filesDir.absolutePath
        env["TMPDIR"] = cacheDir.absolutePath
        env["PATH"] = "/system/bin:/system/xbin"
        env["TERM"] = "xterm-256color"
        envFrom(envJson, env)
        val p = pb.start()
        if (main) mainProc = p else adhoc.add(p)
        val t1 = pump(p.inputStream, RP.OUT)
        val t2 = pump(p.errorStream, RP.ERR)
        val code = p.waitFor()
        t1.join(1500); t2.join(1500)
        if (main) mainProc = null else adhoc.remove(p)
        return code
    }

    private fun pump(ins: java.io.InputStream, kind: Int): Thread = Thread {
        try { ins.bufferedReader().forEachLine { log(kind, it) } } catch (_: Exception) {}
    }.also { it.isDaemon = true; it.start() }

    private fun startAdhoc(cmd: String, dir: String, envJson: String) {
        if (adhoc.size >= 1) { log(RP.FAIL, "Another side command is still running. Wait for it to finish."); return }
        Thread({
            try {
                val code = runShell(cmd, File(dir), envJson, false)
                log(if (code == 0) RP.OK else RP.FAIL, "[exit $code]")
            } catch (e: Throwable) {
                log(RP.FAIL, "Cannot run command: ${e.message}")
            }
        }, "abit-adhoc").start()
    }

    private fun stopMain(reason: String) {
        if (state != "RUNNING" && state != "STARTING") { log(RP.SYS, "Nothing is running."); return }
        setState("STOPPING")
        log(RP.SYS, "$reason. Stopping process...")
        val p = mainProc
        adhoc.forEach { runCatching { it.destroyForcibly() } }
        if (mainKind == "python") {
            ui.postDelayed({
                setState("IDLE", 0, "Stopped")
                dieSoon()
            }, 150)
        } else {
            Thread {
                try {
                    p?.destroy()
                    if (p?.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) != true) p?.destroyForcibly()
                } catch (_: Exception) {}
            }.start()
        }
    }

    private fun dieSoon() {
        ui.postDelayed({ Process.killProcess(Process.myPid()) }, 400)
    }

    // ------------------------------------------------------------------ monitor (stats + license deadline)
    private fun monitorLoop() {
        while (alive) {
            try { Thread.sleep(1000) } catch (_: InterruptedException) { return }
            val dl = deadlineElapsed
            if (dl > 0 && SystemClock.elapsedRealtime() >= dl && state == "RUNNING") {
                deadlineElapsed = 0
                ui.post { stopMain("License expired") }
            }
            if (state == "RUNNING") sendStats()
        }
    }

    private fun sendStats() {
        try {
            val st = File("/proc/self/stat").readText().substringAfterLast(')').trim().split(' ')
            val cpuTicks = st[11].toLong() + st[12].toLong() // utime + stime (fields 14,15)
            val now = SystemClock.elapsedRealtime()
            var cpu = 0f
            if (lastT > 0) {
                val dt = (now - lastT) / 1000f
                val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
                if (dt > 0) cpu = ((cpuTicks - lastCpu) / 100f / dt / cores * 100f).coerceIn(0f, 100f)
            }
            lastCpu = cpuTicks; lastT = now
            val rssPages = File("/proc/self/statm").readText().trim().split(' ')[1].toLong()
            send(RP.S_STATS, Bundle().apply { putFloat("cpu", cpu); putLong("rss", rssPages * 4096L / (1024 * 1024)) })
        } catch (_: Exception) {}
    }
}
