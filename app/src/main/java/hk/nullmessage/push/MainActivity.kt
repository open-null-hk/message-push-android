package hk.nullmessage.push

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.material.card.MaterialCardView
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var connectionStatus: TextView
    private lateinit var statusIndicator: View
    private lateinit var messageCount: TextView
    private lateinit var messageScroll: ScrollView
    private lateinit var messageContainer: LinearLayout
    private lateinit var emptyState: View
    private lateinit var updateCard: View
    private lateinit var updateText: TextView
    private val updateChecker = UpdateChecker()
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private var availableUpdate: AvailableUpdate? = null
    private var updateChecking = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                MessageStore.STATUS -> intent.getStringExtra(MessageStore.TEXT)?.let(::renderStatus)
                MessageStore.MESSAGE -> renderMessages()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.root)
        val initialPadding = listOf(root.paddingLeft, root.paddingTop, root.paddingRight, root.paddingBottom)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                initialPadding[0] + bars.left,
                initialPadding[1] + bars.top,
                initialPadding[2] + bars.right,
                initialPadding[3] + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
        connectionStatus = findViewById(R.id.connectionStatus)
        statusIndicator = findViewById(R.id.statusIndicator)
        messageCount = findViewById(R.id.messageCount)
        messageScroll = findViewById(R.id.messageScroll)
        messageContainer = findViewById(R.id.messageContainer)
        emptyState = findViewById(R.id.emptyState)
        updateCard = findViewById(R.id.updateCard)
        updateText = findViewById(R.id.updateText)
        findViewById<Button>(R.id.updateButton).setOnClickListener {
            availableUpdate?.let { update ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)))
            }
        }
        findViewById<TextView>(R.id.checkUpdateButton).setOnClickListener { checkForUpdates(manual = true) }
        findViewById<ImageButton>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, ConnectionActivity::class.java))
        }
        val filter = IntentFilter().apply {
            addAction(MessageStore.STATUS)
            addAction(MessageStore.MESSAGE)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver, filter)
        renderStatus(MessageStore.status(this))
        renderMessages(requestedMessageId(intent))
        requestNotificationPermission()
        startService(Intent(this, MessagePushService::class.java).putExtra(MessagePushService.EXTRA_SERVER_URL, MessageStore.serverUrl(this)))
        checkForUpdates()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderMessages(requestedMessageId(intent))
    }

    private fun requestedMessageId(intent: Intent): Long? {
        if (!intent.hasExtra(MessagePushService.EXTRA_MESSAGE_ID)) return null
        val id = intent.getLongExtra(MessagePushService.EXTRA_MESSAGE_ID, -1)
        intent.removeExtra(MessagePushService.EXTRA_MESSAGE_ID)
        return id.takeIf { it > 0 }
    }

    private fun renderMessages(targetId: Long? = null) {
        val database = MessageDatabase(this)
        val messages = try {
            if (targetId != null) database.markRead(targetId)
            database.recent()
        } finally {
            database.close()
        }
        messageContainer.removeAllViews()
        messages.forEach { message ->
            val item = layoutInflater.inflate(R.layout.item_message, messageContainer, false)
            item.findViewById<TextView>(R.id.messageContent).text = message.content
            item.findViewById<TextView>(R.id.messageTime).text = if (DateUtils.isToday(message.receivedAt)) {
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.receivedAt))
            } else {
                SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()).format(Date(message.receivedAt))
            }
            val bubble = item.findViewById<MaterialCardView>(R.id.messageBubble)
            bubble.tag = message.id
            if (message.id == targetId) {
                bubble.strokeColor = ContextCompat.getColor(this, R.color.primary)
                bubble.strokeWidth = 3
            }
            messageContainer.addView(item)
        }
        messageCount.text = "${messages.size} 条"
        emptyState.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE
        messageScroll.visibility = if (messages.isEmpty()) View.GONE else View.VISIBLE
        messageScroll.post {
            val target = targetId?.let { messageContainer.findViewWithTag<View>(it) }
            if (target != null) {
                messageScroll.smoothScrollTo(0, (target.top - 48).coerceAtLeast(0))
            } else {
                messageScroll.smoothScrollTo(0, 0)
            }
        }
    }

    private fun renderStatus(text: String) {
        connectionStatus.text = text
        val connected = text.contains("已连接")
        val color = when {
            connected -> R.color.primary
            text.contains("正在") || text.contains("断开") -> R.color.warning
            else -> R.color.text_secondary
        }
        statusIndicator.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, color))
    }

    private fun checkForUpdates(manual: Boolean = false) {
        val preferences = getSharedPreferences("updates", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && now - preferences.getLong("lastCheckedAt", 0) < 6 * 60 * 60 * 1000) return
        if (updateChecking) return
        updateChecking = true
        preferences.edit().putLong("lastCheckedAt", now).apply()
        if (manual) Toast.makeText(this, "正在检查 GitHub Releases", Toast.LENGTH_SHORT).show()
        updateExecutor.execute {
            val result = runCatching { updateChecker.findUpdate(BuildConfig.VERSION_NAME) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                updateChecking = false
                result.onSuccess { update ->
                    availableUpdate = update
                    updateCard.visibility = if (update == null) View.GONE else View.VISIBLE
                    if (update != null) {
                        updateText.text = "发现新版本 v${update.version}"
                    } else if (manual) {
                        Toast.makeText(this, "已是最新版本", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    if (manual) Toast.makeText(this, "暂时无法检查更新", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    override fun onDestroy() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver)
        updateExecutor.shutdownNow()
        super.onDestroy()
    }
}
