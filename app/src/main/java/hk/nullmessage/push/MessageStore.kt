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
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(STATUS).putExtra(TEXT, text))
    }

    fun message(context: Context, text: String) {
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(MESSAGE).putExtra(TEXT, text))
    }

    fun device(context: Context, deviceId: String) {
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(DEVICE).putExtra(TEXT, deviceId))
    }

    fun serverUrl(context: Context): String =
        context.getSharedPreferences("server", Context.MODE_PRIVATE)
            .getString("url", "wss://message-push-worker.shanxuns.workers.dev/v1/device")!!
}
