package hk.nullmessage.push

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager

class MainActivity : AppCompatActivity() {
    private lateinit var serverUrl: EditText
    private lateinit var connectionStatus: TextView
    private lateinit var deviceId: TextView
    private lateinit var lastMessage: TextView
    private lateinit var connectButton: Button
    private var connected = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                MessageStore.STATUS -> {
                    val text = intent.getStringExtra(MessageStore.TEXT) ?: return
                    connectionStatus.text = text
                    connected = text.contains("已连接")
                    connectButton.text = if (connected) "断开" else "连接"
                }
                MessageStore.DEVICE -> deviceId.text = intent.getStringExtra(MessageStore.TEXT)
                MessageStore.MESSAGE -> lastMessage.text = intent.getStringExtra(MessageStore.TEXT)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        serverUrl = findViewById(R.id.serverUrl)
        connectionStatus = findViewById(R.id.connectionStatus)
        deviceId = findViewById(R.id.deviceId)
        lastMessage = findViewById(R.id.lastMessage)
        connectButton = findViewById(R.id.connectButton)
        serverUrl.setText(MessageStore.serverUrl(this))
        connectButton.setOnClickListener {
            if (connected) {
                stopService(Intent(this, MessagePushService::class.java).setAction(MessagePushService.ACTION_DISCONNECT))
                connected = false
                connectButton.text = "连接"
                connectionStatus.text = "未连接"
            } else {
                requestNotificationPermission()
                val url = serverUrl.text.toString().trim()
                getSharedPreferences("server", MODE_PRIVATE).edit().putString("url", url).apply()
                startService(Intent(this, MessagePushService::class.java).putExtra(MessagePushService.EXTRA_SERVER_URL, url))
            }
        }
        val filter = IntentFilter().apply {
            addAction(MessageStore.STATUS)
            addAction(MessageStore.DEVICE)
            addAction(MessageStore.MESSAGE)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver, filter)
        requestNotificationPermission()
        startService(Intent(this, MessagePushService::class.java).putExtra(MessagePushService.EXTRA_SERVER_URL, MessageStore.serverUrl(this)))
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    override fun onDestroy() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver)
        super.onDestroy()
    }
}
