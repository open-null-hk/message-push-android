package hk.nullmessage.push

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager

class ConnectionActivity : AppCompatActivity() {
    private lateinit var serverUrl: EditText
    private lateinit var connectionStatus: TextView
    private lateinit var connectionDetail: TextView
    private lateinit var statusIndicator: View
    private lateinit var deviceId: TextView
    private lateinit var connectButton: Button
    private var connected = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                MessageStore.STATUS -> intent.getStringExtra(MessageStore.TEXT)?.let(::renderStatus)
                MessageStore.DEVICE -> deviceId.text = intent.getStringExtra(MessageStore.TEXT)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_connection)
        val root = findViewById<View>(R.id.connectionRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
        serverUrl = findViewById(R.id.serverUrl)
        connectionStatus = findViewById(R.id.connectionStatus)
        connectionDetail = findViewById(R.id.connectionDetail)
        statusIndicator = findViewById(R.id.statusIndicator)
        deviceId = findViewById(R.id.deviceId)
        connectButton = findViewById(R.id.connectButton)
        findViewById<ImageButton>(R.id.backButton).setOnClickListener { finish() }
        serverUrl.setText(MessageStore.serverUrl(this))
        deviceId.text = MessageStore.deviceId(this) ?: "注册后生成"
        renderStatus(MessageStore.status(this))
        connectButton.setOnClickListener {
            if (connected) {
                stopService(Intent(this, MessagePushService::class.java))
                MessageStore.status(this, "未连接")
                renderStatus("未连接")
            } else {
                val url = serverUrl.text.toString().trim()
                getSharedPreferences("server", MODE_PRIVATE).edit().putString("url", url).apply()
                startService(Intent(this, MessagePushService::class.java).putExtra(MessagePushService.EXTRA_SERVER_URL, url))
            }
        }
        findViewById<Button>(R.id.copyDeviceId).setOnClickListener {
            val id = deviceId.text.toString()
            if (!id.matches(Regex("[0-9a-f]{64}"))) return@setOnClickListener
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("设备 ID", id))
            Toast.makeText(this, "设备 ID 已复制", Toast.LENGTH_SHORT).show()
        }
        val filter = IntentFilter().apply {
            addAction(MessageStore.STATUS)
            addAction(MessageStore.DEVICE)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver, filter)
    }

    private fun renderStatus(text: String) {
        connectionStatus.text = text
        connected = text.contains("已连接")
        connectButton.text = if (connected) "断开连接" else "立即连接"
        connectionDetail.text = when {
            connected -> "Cloudflare Workers · WSS 通道正常"
            text.contains("正在") -> "正在建立安全连接"
            text.contains("断开") -> "连接中断，自动重连已启用"
            else -> "启动后自动建立安全长连接"
        }
        val color = when {
            connected -> R.color.primary
            text.contains("正在") || text.contains("断开") -> R.color.warning
            else -> R.color.text_secondary
        }
        statusIndicator.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, color))
    }

    override fun onDestroy() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver)
        super.onDestroy()
    }
}
