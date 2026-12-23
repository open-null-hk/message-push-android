package hk.nullmessage.push

import android.content.Context
import android.content.Intent
import androidx.localbroadcastmanager.content.LocalBroadcastManager

object MessageStore {
    const val STATUS = "hk.nullmessage.push.STATUS"
    const val MESSAGE = "hk.nullmessage.push.MESSAGE"
    const val DEVICE = "hk.nullmessage.push.DEVICE"
    const val TEXT = "text"

    fun status(context: Context, text: String) {
        state(context).edit().putString(STATUS, text).apply()
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(STATUS).putExtra(TEXT, text))
    }

    fun status(context: Context): String = state(context).getString(STATUS, "未连接")!!

    fun message(context: Context, text: String) {
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(MESSAGE).putExtra(TEXT, text))
    }

    fun device(context: Context, deviceId: String) {
        state(context).edit().putString(DEVICE, deviceId).apply()
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(DEVICE).putExtra(TEXT, deviceId))
    }

    fun deviceId(context: Context): String? = state(context).getString(DEVICE, null)

    private fun state(context: Context) = context.getSharedPreferences("state", Context.MODE_PRIVATE)

    fun serverUrl(context: Context): String =
        context.getSharedPreferences("server", Context.MODE_PRIVATE)
            .getString("url", "wss://message-push-worker.shanxuns.workers.dev/v1/device")!!
}
