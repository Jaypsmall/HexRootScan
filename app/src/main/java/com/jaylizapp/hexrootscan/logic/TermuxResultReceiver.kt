package com.jaylizapp.hexrootscan.logic

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

object TermuxRunCommandContract {
    const val PACKAGE = "com.termux"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    const val SERVICE = "com.termux.app.RunCommandService"
    const val BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
    const val HOME_PATH = "/data/data/com.termux/files/home"
    const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
    const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
    const val EXTRA_COMMAND_DESCRIPTION = "com.termux.RUN_COMMAND_COMMAND_DESCRIPTION"
    const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
    const val ACTION_RESULT = "com.jaylizapp.hexrootscan.TERMUX_RESULT"
    const val EXTRA_EXECUTION_ID = "hexrootscan.execution_id"
    const val EXTRA_STDOUT = "hexrootscan.stdout"
    const val EXTRA_STDERR = "hexrootscan.stderr"
    const val EXTRA_EXIT_CODE = "hexrootscan.exit_code"
    const val EXTRA_ERROR_CODE = "hexrootscan.error_code"
    const val EXTRA_ERROR_MESSAGE = "hexrootscan.error_message"
}

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = intent.getBundleExtra("result")
        val relay = Intent(TermuxRunCommandContract.ACTION_RESULT)
            .setPackage(context.packageName)
            .putExtra(TermuxRunCommandContract.EXTRA_EXECUTION_ID, intent.getIntExtra(TermuxRunCommandContract.EXTRA_EXECUTION_ID, -1))
            .putExtra(TermuxRunCommandContract.EXTRA_STDOUT, result?.getString("stdout").orEmpty())
            .putExtra(TermuxRunCommandContract.EXTRA_STDERR, result?.getString("stderr").orEmpty())
            .putExtra(TermuxRunCommandContract.EXTRA_EXIT_CODE, result?.getInt("exitCode", -1) ?: -1)
            .putExtra(TermuxRunCommandContract.EXTRA_ERROR_CODE, result?.getInt("err", -1) ?: -1)
            .putExtra(TermuxRunCommandContract.EXTRA_ERROR_MESSAGE, result?.getString("errmsg").orEmpty())
        context.sendBroadcast(relay)
    }
}
