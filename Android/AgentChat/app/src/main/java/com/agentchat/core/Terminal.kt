package com.agentchat.core

import android.content.Context
import android.os.Build
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class Terminal(private val ctx: Context) {
    private val binDir = File(ctx.filesDir, "bin")
    private val busybox = File(binDir, "busybox")
    private val http = OkHttpClient.Builder().readTimeout(120, TimeUnit.SECONDS).build()

    val terminalInstalled get() = busybox.exists()

    // ---------- Терминал (busybox sh = bash-подобная оболочка) ----------
    suspend fun installTerminal(onProgress: (String) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
            val file = if (abi.contains("64")) "busybox-armv8l" else "busybox-armv7l"
            val url = "https://busybox.net/downloads/binaries/1.31.0-defconfig-multiarch-musl/$file"
            withContext(Dispatchers.Main) { onProgress("Скачиваю $file…") }
            binDir.mkdirs()
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                check(r.isSuccessful) { "HTTP ${r.code}" }
                busybox.outputStream().use { o -> r.body!!.byteStream().copyTo(o) }
            }
            busybox.setExecutable(true, false)
            withContext(Dispatchers.Main) { onProgress("Устанавливаю команды…") }
            Runtime.getRuntime().exec(arrayOf(busybox.absolutePath, "--install", "-s", binDir.absolutePath)).waitFor()
            "Терминал установлен (busybox)"
        }
    }

    suspend fun bash(cmd: String, s: AppSettings, timeoutSec: Long = 120): String = withContext(Dispatchers.IO) {
        Safety.check(cmd)?.let { return@withContext "ЗАБЛОКИРОВАНО защитой: $it. Команда не выполнена." }
        File(s.rootDir).mkdirs()
        val path = "${binDir.absolutePath}:/system/bin:/system/xbin"
        val shell = if (busybox.exists()) listOf(busybox.absolutePath, "sh", "-c") else listOf("/system/bin/sh", "-c")
        val full = if (s.rootAccess) {
            val inner = "cd '${s.rootDir}' && $cmd"
            listOf("su", "-c", inner)
        } else shell + cmd
        val pb = ProcessBuilder(full).directory(File(s.rootDir)).redirectErrorStream(true)
        pb.environment().apply {
            put("PATH", path)
            put("HOME", s.rootDir)
            put("TERM", "xterm")
            if (s.githubToken.isNotBlank()) put("GITHUB_TOKEN", s.githubToken)
        }
        try {
            val p = pb.start()
            val sb = StringBuilder()
            val reader = Thread { p.inputStream.bufferedReader().use { r ->
                val buf = CharArray(4096)
                while (true) { val n = r.read(buf); if (n < 0) break; if (sb.length < 30000) sb.append(buf, 0, n) }
            } }
            reader.start()
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); sb.append("\n[таймаут ${timeoutSec}с]") }
            reader.join(1000)
            val code = if (p.isAlive) -1 else p.exitValue()
            sb.toString().take(20000) + "\n[exit $code]"
        } catch (e: Exception) {
            "Ошибка запуска: ${e.message}"
        }
    }

    // ---------- Python (Chaquopy) ----------
    private fun py(): Python {
        if (!Python.isStarted()) Python.start(AndroidPlatform(ctx))
        val p = Python.getInstance()
        p.getModule("runner").callAttr("setup", File(ctx.filesDir, "pylibs").absolutePath)
        return p
    }

    suspend fun initPython(): Result<String> = withContext(Dispatchers.IO) {
        runCatching { "Python " + py().getModule("runner").callAttr("setup", File(ctx.filesDir, "pylibs").absolutePath).toString() }
    }

    suspend fun installPyPackage(name: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { py().getModule("runner").callAttr("install", name).toString() }
    }

    suspend fun python(code: String, s: AppSettings, timeoutSec: Long = 120): String = withContext(Dispatchers.IO) {
        // тот же фильтр на строки с os.system / subprocess
        Regex("""(os\.system|subprocess\.\w+|popen)\s*\(\s*[frb]*["']([^"']*)["']""").findAll(code).forEach {
            Safety.check(it.groupValues[2])?.let { r -> return@withContext "ЗАБЛОКИРОВАНО защитой: $r." }
        }
        var result = "[таймаут ${timeoutSec}с]"
        val env = AppJson.encodeToString(
            if (s.githubToken.isNotBlank()) mapOf("GITHUB_TOKEN" to s.githubToken) else emptyMap<String, String>()
        )
        val t = Thread {
            result = try {
                py().getModule("runner").callAttr("run", code, s.rootDir, env).toString()
            } catch (e: Throwable) { "Ошибка Python: ${e.message}" }
        }
        t.start(); t.join(timeoutSec * 1000)
        result.take(20000)
    }
}
