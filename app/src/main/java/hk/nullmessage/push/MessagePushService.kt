package hk.nullmessage.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import kotlin.math.min

class MessagePushService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var credentials: DeviceCredentials
    private var webSocket: WebSocket? = null
    private var serverUrl: String? = null
    private var stopped = false
    private var attempts = 0

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate")
        credentials = DeviceCredentials(this)
        createChannels()
        startForeground(NOTIFICATION_ID, notification("等待连接", false))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            stopSelf()
            return START_NOT_STICKY
        }
        val url = intent?.getStringExtra(EXTRA_SERVER_URL) ?: MessageStore.serverUrl(this)
        Log.d(TAG, "onStartCommand url=$url socket=${webSocket != null}")
        if (webSocket == null || serverUrl != url) {
            closeSocket()
            serverUrl = url
            stopped = false
            attempts = 0
            connect()
        }
        return START_STICKY
    }

    private fun connect() {
        if (stopped) return
        Log.d(TAG, "connect ${serverUrl!!}")
        MessageStore.status(this, "正在连接 Cloudflare…")
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .pingInterval(4, TimeUnit.MINUTES)
            .build()
        val request = Request.Builder().url(serverUrl!!).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "onOpen HTTP ${response.code}")
                attempts = 0
                val registration = encodeFrame(MessageType.REGISTER, credentials.registrationPayload())
                val sent = webSocket.send(ByteString.of(*registration))
                Log.d(TAG, "registration sent=$sent")
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleFrame(webSocket, decodeFrame(bytes.toByteArray()))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                webSocket.close(1003, "Binary required")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.w(TAG, "onClosed code=$code reason=$reason")
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "onFailure HTTP ${response?.code}", t)
                scheduleReconnect()
            }
        })
    }

    private fun handleFrame(socket: WebSocket, frame: Frame) {
        when (frame.type) {
            MessageType.REGISTER_RESULT -> {
                if (frame.payload.size != 50 || frame.payload[0].toInt() != 0) {
                    socket.close(1008, "Registration failed")
                    return
                }
                val keyVersion = frame.payload[1].toInt()
                val deviceId = frame.payload.copyOfRange(2, 34)
                val proof = frame.payload.copyOfRange(34, 50)
                credentials.save(keyVersion, deviceId, proof)
                Log.d(TAG, "registered device=${deviceId.toHex()}")
                MessageStore.device(this, deviceId.toHex())
                MessageStore.status(this, "已连接 · WSS")
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, notification("已连接 · WSS", true))
            }
            MessageType.PUSH -> {
                val text = frame.payload.toUtf8()
                Log.d(TAG, "push id=${frame.messageId} bytes=${frame.payload.size}")
                MessageStore.message(this, text)
                if (frame.messageId != null) {
                    val acknowledged = socket.send(encodeFrame(MessageType.ACK, messageId = frame.messageId).let { ByteString.of(*it) })
                    Log.d(TAG, "ack sent=$acknowledged")
                }
                showMessageNotification(text)
            }
            MessageType.ERROR -> MessageStore.status(this, "协议错误：${frame.payload.toUtf8()}")
        }
    }

    private fun scheduleReconnect() {
        if (stopped) return
        closeSocket()
        attempts += 1
        val delay = min(60_000L, 1_000L * attempts * attempts) + (0..1000).random()
        Log.d(TAG, "reconnect attempt=$attempts delay=$delay")
        MessageStore.status(this, "连接断开，${delay / 1000} 秒后重连")
        handler.postDelayed({
            if (!stopped) connect()
        }, delay)
    }

    private fun closeSocket() {
        webSocket?.cancel()
        webSocket = null
    }

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        closeSocket()
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("connection", "推送连接", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("messages", "消息通知", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun notification(text: String, connected: Boolean): Notification {
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "connection")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Message Push")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun showMessageNotification(text: String) {
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val message = NotificationCompat.Builder(this, "messages")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("新消息")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java)
            .notify(System.currentTimeMillis().toInt(), message)
    }

    companion object {
        const val ACTION_DISCONNECT = "hk.nullmessage.push.DISCONNECT"
        const val EXTRA_SERVER_URL = "serverUrl"
        private const val TAG = "MessagePush"
        private const val NOTIFICATION_ID = 1001
    }
}
