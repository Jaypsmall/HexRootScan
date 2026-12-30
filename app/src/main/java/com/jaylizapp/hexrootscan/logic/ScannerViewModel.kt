package com.jaylizapp.hexrootscan.logic

import android.app.Application
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.app.Activity
import android.app.PendingIntent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.withContext
import java.io.*
import java.text.SimpleDateFormat
import java.util.*

enum class Screen {
    SCANNER, TERMINAL, EXPLORER, SHODAN, DNSENUM, INSTALLER, SETTINGS
}

enum class ThemeAccent {
    BLUE, RED
}

enum class ExecutionStatus {
    IDLE, WORKING, FINISHED
}

class ScannerViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("hex_prefs", Context.MODE_PRIVATE)
    
    var currentScreen by mutableStateOf(Screen.SCANNER)
    var status by mutableStateOf(ExecutionStatus.IDLE)
    
    var target by mutableStateOf("")
    var options by mutableStateOf("-sT -Pn -T4")
    var logs by mutableStateOf(listOf("💀 SYSTEM INITIALIZED - READY FOR RECON"))
    
    var terminalLogs by mutableStateOf(listOf("HEX-ROOT-TERMINAL v1.2", "Hybrid Engine Active", ""))
    var terminalInput by mutableStateOf("")

    var isDarkMode by mutableStateOf(true)
    @set:JvmName("setThemeAccentProperty")
    var themeAccent by mutableStateOf(
        try {
            ThemeAccent.valueOf(prefs.getString("theme_accent", "BLUE") ?: "BLUE")
        } catch (_: Exception) {
            ThemeAccent.BLUE
        }
    )
        private set
    var useRootMode by mutableStateOf(prefs.getBoolean("use_root_mode", false))
    var rootStatusMessage by mutableStateOf(if (prefs.getBoolean("use_root_mode", false)) "Root mode active (su)" else "User mode active")
    var shodanKey by mutableStateOf(prefs.getString("shodan_key", "") ?: "")
    var shodanResults by mutableStateOf(listOf("Shodan results will appear here."))

    fun setThemeAccent(accent: ThemeAccent) {
        themeAccent = accent
        prefs.edit().putString("theme_accent", accent.name).apply()
        updateLogs("[THEME] Accent theme changed to ${accent.name}")
    }

    val currentAccentColor: androidx.compose.ui.graphics.Color
        get() = if (themeAccent == ThemeAccent.RED) androidx.compose.ui.graphics.Color(0xFFFF2A4B) else androidx.compose.ui.graphics.Color(0xFF3E6BDB)

    val currentAccentLowColor: androidx.compose.ui.graphics.Color
        get() = if (themeAccent == ThemeAccent.RED) androidx.compose.ui.graphics.Color(0xFF5A101C) else androidx.compose.ui.graphics.Color(0xFF3E69DB)

    var explorerFiles by mutableStateOf(listOf<File>())
    var selectedFileContent by mutableStateOf<String?>(null)
    val exportDir = File(application.getExternalFilesDir(null), "Exports")

    var triageResults by mutableStateOf(listOf<Pair<String, String>>())
    var showTriageDialog by mutableStateOf(false)

    private var nextTermuxCommandId = 1
    private val pendingTermuxCommands = mutableSetOf<Int>()
    private val termuxTimeouts = mutableMapOf<Int, Job>()
    private val termuxResultsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { intent?.let(::handleTermuxResult) }
    }

    init {
        val filter = IntentFilter(TermuxRunCommandContract.ACTION_RESULT)
        if (Build.VERSION.SDK_INT >= 33) {
            getApplication<Application>().registerReceiver(termuxResultsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            getApplication<Application>().registerReceiver(termuxResultsReceiver, filter)
        }
        if (!exportDir.exists()) exportDir.mkdirs()
        refreshExplorer()
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(termuxResultsReceiver)
        termuxTimeouts.values.forEach(Job::cancel)
        super.onCleared()
    }

    fun updateShodanKey(newKey: String) {
        shodanKey = newKey
        prefs.edit().putString("shodan_key", newKey).apply()
    }

    private fun stripAnsi(text: String): String {
        return text.replace(Regex("\u001B\\[[0-9;]*[mK]"), "")
    }

    fun reportTermuxSetupRequired(reason: String? = null) {
        if (!reason.isNullOrBlank()) updateLogs("![SETUP] $reason")
        updateLogs("![SETUP] Install and open Termux at least once.")
        updateLogs("![SETUP] Grant HexRootScan “Run commands in Termux environment” permission.")
        updateLogs("![SETUP] Enable allow-external-apps=true in ~/.termux/termux.properties, then run termux-reload-settings.")
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun toggleRootMode(enabled: Boolean) {
        useRootMode = enabled
        prefs.edit().putBoolean("use_root_mode", enabled).apply()
        rootStatusMessage = if (enabled) "Root mode active (su)" else "User mode active"
        updateLogs(if (enabled) "[ROOT] Command mode set to ROOT (su)" else "[ROOT] Command mode set to USER")
    }

    fun requestRootPermission() {
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                rootStatusMessage = "Requesting Superuser permission..."
                updateLogs("[ROOT] Requesting Superuser permission (su)...")
            }
            try {
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
                val exitCode = process.waitFor()
                val output = process.inputStream.bufferedReader().readText().trim()
                withContext(Dispatchers.Main) {
                    if (exitCode == 0) {
                        rootStatusMessage = "Root granted: $output"
                        updateLogs("[ROOT] Superuser access GRANTED ($output)")
                        toggleRootMode(true)
                    } else {
                        val err = process.errorStream.bufferedReader().readText().trim()
                        rootStatusMessage = "Root denied or failed"
                        updateLogs("![ERR] Superuser request denied: $err")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    rootStatusMessage = "Root unavailable"
                    updateLogs("![ERR] Root binary (su) unavailable: ${e.localizedMessage ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    fun runCommandAuto(command: String) {
        val termuxBinDir = File("/data/data/com.termux/files/usr/bin")
        if (useRootMode || (termuxBinDir.exists() && termuxBinDir.canRead())) {
            runCommandDirect(command)
        } else {
            runTermuxCommand(command)
        }
    }

    fun runCommandDirect(command: String) {
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                status = ExecutionStatus.WORKING
                updateLogs("[LOCAL] ${if (useRootMode) "[ROOT] " else ""}$ $command")
            }
            try {
                val termuxBin = "/data/data/com.termux/files/usr/bin"
                val termuxHome = "/data/data/com.termux/files/home"
                val envPath = "PATH=$termuxBin:\$PATH; export HOME=$termuxHome"
                val shellCmd = if (useRootMode && !command.trim().startsWith("su") && !command.trim().startsWith("tsu")) {
                    arrayOf("su", "-c", "export $envPath; $command")
                } else {
                    arrayOf("sh", "-c", "export $envPath; $command")
                }

                val workDir = File(termuxHome).let { if (it.exists()) it else getApplication<Application>().filesDir }
                val process = ProcessBuilder(*shellCmd)
                    .directory(workDir)
                    .redirectErrorStream(true)
                    .start()

                val reader = process.inputStream.bufferedReader(Charsets.UTF_8)
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line ?: break
                    if (l.isNotBlank()) {
                        withContext(Dispatchers.Main) {
                            updateLogs(stripAnsi(l))
                        }
                    }
                }
                val exitCode = process.waitFor()
                withContext(Dispatchers.Main) {
                    if (exitCode != 0) {
                        updateLogs("![WARN] Command finished with exit code $exitCode")
                    }
                    status = ExecutionStatus.FINISHED
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    updateLogs("![INFO] Shell fallback: ${e.message}. Executing via Termux service...")
                    runTermuxCommand(command)
                }
            } finally {
                delay(1200)
                withContext(Dispatchers.Main) {
                    if (pendingTermuxCommands.isEmpty()) status = ExecutionStatus.IDLE
                }
            }
        }
    }

    fun runTermuxCommand(command: String) {
        val app = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(app, TermuxRunCommandContract.PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            reportTermuxSetupRequired("Termux command permission is not granted.")
            return
        }
        val installed = try {
            app.packageManager.getPackageInfo(TermuxRunCommandContract.PACKAGE, 0)
            true
        } catch (_: Exception) { false }
        if (!installed) {
            reportTermuxSetupRequired("Termux is not installed. Install and open Termux, then retry.")
            return
        }

        val effectiveCmd = if (useRootMode && !command.trim().startsWith("su") && !command.trim().startsWith("tsu")) {
            "su -c ${shellQuote(command)}"
        } else {
            command
        }

        val id = nextTermuxCommandId++
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val callbackIntent = Intent(app, TermuxResultReceiver::class.java)
            .putExtra(TermuxRunCommandContract.EXTRA_EXECUTION_ID, id)
        val callback = PendingIntent.getBroadcast(app, id, callbackIntent, flags)
        val termuxIntent = Intent(TermuxRunCommandContract.ACTION_RUN_COMMAND).apply {
            setClassName(TermuxRunCommandContract.PACKAGE, TermuxRunCommandContract.SERVICE)
            putExtra(TermuxRunCommandContract.EXTRA_COMMAND_PATH, TermuxRunCommandContract.BASH_PATH)
            putExtra(TermuxRunCommandContract.EXTRA_ARGUMENTS, arrayOf("-lc", effectiveCmd))
            putExtra(TermuxRunCommandContract.EXTRA_WORKDIR, TermuxRunCommandContract.HOME_PATH)
            putExtra(TermuxRunCommandContract.EXTRA_BACKGROUND, true)
            putExtra(TermuxRunCommandContract.EXTRA_COMMAND_LABEL, "HexRootScan")
            putExtra(TermuxRunCommandContract.EXTRA_COMMAND_DESCRIPTION, "Run the selected command in Termux.")
            putExtra(TermuxRunCommandContract.EXTRA_PENDING_INTENT, callback)
        }

        pendingTermuxCommands.add(id)
        status = ExecutionStatus.WORKING
        updateLogs("[TERMUX] ${if (useRootMode) "[ROOT] " else ""}$ $command")
        try {
            app.startService(termuxIntent)
            termuxTimeouts[id] = viewModelScope.launch {
                delay(15 * 60 * 1000L)
                if (pendingTermuxCommands.remove(id)) {
                    termuxTimeouts.remove(id)
                    updateLogs("![WARN] No result from Termux. Check its permission and allow-external-apps setting.")
                    finishTermuxStatusWhenIdle()
                }
            }
        } catch (e: Exception) {
            pendingTermuxCommands.remove(id)
            updateLogs("![ERR] Could not start Termux command: ${e.localizedMessage ?: e.javaClass.simpleName}")
            finishTermuxStatusWhenIdle()
        }
    }

    private fun handleTermuxResult(intent: Intent) {
        val id = intent.getIntExtra(TermuxRunCommandContract.EXTRA_EXECUTION_ID, -1)
        if (!pendingTermuxCommands.remove(id)) return
        termuxTimeouts.remove(id)?.cancel()
        val stdout = intent.getStringExtra(TermuxRunCommandContract.EXTRA_STDOUT).orEmpty().takeLast(16_000)
        val stderr = intent.getStringExtra(TermuxRunCommandContract.EXTRA_STDERR).orEmpty().takeLast(8_000)
        val exitCode = intent.getIntExtra(TermuxRunCommandContract.EXTRA_EXIT_CODE, -1)
        val errorCode = intent.getIntExtra(TermuxRunCommandContract.EXTRA_ERROR_CODE, Activity.RESULT_OK)
        val errorMessage = intent.getStringExtra(TermuxRunCommandContract.EXTRA_ERROR_MESSAGE).orEmpty()
        if (errorCode != Activity.RESULT_OK || errorMessage.isNotBlank()) {
            updateLogs("![ERR] Termux: ${errorMessage.ifBlank { "command could not be started" }}")
        }
        stdout.lineSequence().filter(String::isNotBlank).forEach { updateLogs("[TERMUX] ${stripAnsi(it)}") }
        stderr.lineSequence().filter(String::isNotBlank).forEach { updateLogs("![ERR] ${stripAnsi(it)}") }
        if (exitCode != 0) updateLogs("![ERR] Termux command exited with code $exitCode")
        if (stdout.isBlank() && stderr.isBlank() && errorMessage.isBlank()) updateLogs("[TERMUX] Command finished with exit code $exitCode")
        finishTermuxStatusWhenIdle()
    }

    private fun finishTermuxStatusWhenIdle() {
        if (pendingTermuxCommands.isNotEmpty()) {
            status = ExecutionStatus.WORKING
            return
        }
        status = ExecutionStatus.FINISHED
        viewModelScope.launch {
            delay(1800)
            if (pendingTermuxCommands.isEmpty() && status == ExecutionStatus.FINISHED) status = ExecutionStatus.IDLE
        }
    }

    fun runShodanScan(useApiKey: Boolean = false) {
        val requestedTarget = target.trim()
        val requestedKey = shodanKey.trim()
        val source = if (useApiKey) "SHODAN API" else "SHODAN FREE API"
        if (requestedTarget.isBlank()) {
            shodanResults = listOf("Enter an IP address or host name first.")
            return
        }
        if (!Regex("^[A-Za-z0-9.-]{1,253}$").matches(requestedTarget)) {
            shodanResults = listOf("Invalid target. Use an IP address or host name.")
            return
        }
        if (useApiKey && requestedKey.isBlank()) {
            shodanResults = listOf("Enter a Shodan API key to use API SCAN.")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                status = ExecutionStatus.WORKING
                shodanResults = listOf("Connecting to $source…")
            }
            var connection: HttpURLConnection? = null
            try {
                val safeTarget = Uri.encode(requestedTarget)
                val endpoint = if (useApiKey) {
                    "https://api.shodan.io/shodan/host/$safeTarget?key=${Uri.encode(requestedKey)}"
                } else "https://internetdb.shodan.io/$safeTarget"
                connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }?.take(16_000).orEmpty()
                val output = listOf("[$source] HTTP $code") + formatJsonOrRaw(body).lines()
                withContext(Dispatchers.Main) {
                    shodanResults = output
                    output.forEach(::updateLogs)
                    status = ExecutionStatus.FINISHED
                }
            } catch (e: Exception) {
                val output = listOf("[$source] Request failed", e.localizedMessage ?: e.javaClass.simpleName)
                withContext(Dispatchers.Main) {
                    shodanResults = output
                    output.forEach(::updateLogs)
                    status = ExecutionStatus.FINISHED
                }
            } finally {
                connection?.disconnect()
                delay(1500)
                withContext(Dispatchers.Main) { status = ExecutionStatus.IDLE }
            }
        }
    }

    private fun formatJsonOrRaw(body: String): String {
        if (body.isBlank()) return "No response body."
        return try { JSONObject(body).toString(2) } catch (_: Exception) {
            try { JSONArray(body).toString(2) } catch (_: Exception) { body }
        }
    }

    private fun updateLogs(newLine: String) {
        val currentLogs = logs.toMutableList()
        if (currentLogs.size > 1000) currentLogs.removeAt(0)
        logs = currentLogs + newLine
        
        if (currentScreen == Screen.TERMINAL) {
            val currentTerm = terminalLogs.toMutableList()
            if (currentTerm.size > 1000) currentTerm.removeAt(0)
            terminalLogs = currentTerm + newLine
        }
    }
    
    fun clearLogs() {
        logs = listOf("💀 TERMINAL RESET")
    }

    fun clearTerminalLogs() {
        terminalLogs = listOf("HEX-ROOT-TERMINAL v1.2", "Terminal Reset", "")
    }

    fun runTerminalCommand(execute: (String) -> Unit) {
        val cmd = terminalInput.trim()
        if (cmd.isEmpty()) return
        terminalLogs = terminalLogs + "termux@hex:~$ $cmd"
        terminalInput = ""
        execute(cmd)
    }

    fun exportLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val fileName = "scan_$timeStamp.txt"
                val file = File(exportDir, fileName)
                file.writeText(logs.joinToString("\n"))
                withContext(Dispatchers.Main) {
                    updateLogs("[✔] EXPORTED TO: $fileName")
                    refreshExplorer()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { updateLogs("![ERR] EXPORT FAILED: ${e.message}") }
            }
        }
    }

    fun refreshExplorer() {
        explorerFiles = exportDir.listFiles()?.toList()?.sortedByDescending { it.lastModified() } ?: listOf()
    }

    fun openFile(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val content = file.readText()
                withContext(Dispatchers.Main) {
                    selectedFileContent = content
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    updateLogs("![ERR] FAILED TO OPEN FILE: ${e.message}")
                }
            }
        }
    }

    fun runTriage() {
        val allText = logs.joinToString("\n")
        val ports = parsePorts(allText)
        val recommendations = mutableListOf<Pair<String, String>>()
        ports.forEach { port -> recommendations.addAll(getRecommendations(port)) }
        if (target.isNotEmpty()) {
            val safeTarget = shellQuote(target)
            recommendations.add("Whois Info" to "whois $safeTarget")
            recommendations.add("IP Info (CURL)" to "curl -sS --max-time 8 ${shellQuote("https://ipinfo.io/$target")}")
        }
        triageResults = recommendations.distinct()
        showTriageDialog = true
    }

    private fun parsePorts(text: String): List<Int> {
        val ports = mutableSetOf<Int>()
        val regex = Regex("""(\d{1,5})/(tcp|udp)""")
        regex.findAll(text).forEach { match ->
            match.groupValues[1].toIntOrNull()?.let { if (it in 1..65535) ports.add(it) }
        }
        return ports.sorted()
    }

    private fun getRecommendations(port: Int): List<Pair<String, String>> {
        val recs = mutableListOf<Pair<String, String>>()
        val t = target.ifEmpty { "TARGET" }
        val safeTarget = shellQuote(t)
        recs.add("Nmap Service Detect (P$port)" to "nmap -sT -sV -p $port $safeTarget")
        when (port) {
            80, 8080, 8000, 81 -> {
                recs.add("HTTP Headers (P$port)" to "curl -I --max-time 8 ${shellQuote("http://$t:$port")}")
                recs.add("WhatWeb (P$port)" to "cd \"\$HOME/WhatWeb\" && bundle exec ./whatweb ${shellQuote("http://$t:$port")}")
            }
            443, 8443, 7443 -> {
                recs.add("HTTPS Headers (P$port)" to "curl -I -k --max-time 8 ${shellQuote("https://$t:$port")}")
                recs.add("WhatWeb SSL (P$port)" to "cd \"\$HOME/WhatWeb\" && bundle exec ./whatweb ${shellQuote("https://$t:$port")}")
            }
            21 -> recs.add("FTP Banner (P21)" to "timeout 5 nc -w 3 $safeTarget 21")
            22 -> recs.add("SSH Banner (P22)" to "timeout 5 nc -w 3 $safeTarget 22")
            25, 587, 465 -> recs.add("SMTP EHLO (P$port)" to "echo EHLO | nc -w 3 $safeTarget $port")
            53 -> recs.add("DNS Zone Transfer" to "dig @$safeTarget axfr")
        }
        return recs
    }
}
