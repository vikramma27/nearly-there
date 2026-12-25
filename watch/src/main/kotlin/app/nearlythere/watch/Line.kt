package app.nearlythere.watch

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import app.nearlythere.engine.*
import app.nearlythere.look.R as Look
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale

class Watch : Application() { val line by lazy { Line(this) } }

/** The line to the phone. It is only used while someone looks at the watch, and nothing that comes over it is stored. */
class Line(private val app: Watch) {
    enum class Reach { LOOKING, NO_PHONE, NO_APP, SILENT, ON }
    /** [at] is when it came, in time since the watch started. */
    class Seen(val glance: Glance, val at: Long)

    private val _reach = MutableStateFlow(Reach.LOOKING); val reach: StateFlow<Reach> = _reach
    private val _seen = MutableStateFlow<Seen?>(null); val seen: StateFlow<Seen?> = _seen
    private val prefs = app.getSharedPreferences("watch", Context.MODE_PRIVATE)
    /** The watch speaks the language of the phone's app, also before the phone has answered. */
    val tag = MutableStateFlow(prefs.getString("tag", null))
    @Volatile private var phone: String? = null
    private val cable = if (BuildConfig.TRIAL) Cable(Air2Wrist.PORT, false) { p, b -> heard(p, b) } else null

    fun words(tag: String? = this.tag.value): Context = if (tag == null) app else app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })

    private fun heard(path: String, data: ByteArray) {
        if (path != Air2Wrist.GLANCE) return Wake.heard(app, path, data)
        val g = Glance.read(data) ?: run { Log.i("NearlyThere", "a message of another version"); _reach.value = Reach.NO_APP; return }
        val t = SystemClock.elapsedRealtime()
        if (BuildConfig.TRIAL) Log.i("NearlyThere", "glance ${data.size} B ${g.phase} mine=${g.mine?.seconds} theirs=${g.theirs?.seconds} turn=${g.turn?.kind} ${g.turn?.metres} at $t")
        if (g.tag != tag.value) { tag.value = g.tag; prefs.edit { putString("tag", g.tag) } }
        if (g.phase != Glance.Phase.TRIP && _seen.value?.glance?.phase == Glance.Phase.TRIP) Wake.heard(app, Air2Wrist.END, data)
        _seen.value = Seen(g, t); _reach.value = Reach.ON
    }

    /** Says hello to the phone for as long as the app is on the screen. The phone answers with what is to be seen, and stops when the hellos stop. */
    suspend fun look(slow: () -> Boolean) {
        val l = MessageClient.OnMessageReceivedListener { heard(it.path, it.data) }
        if (cable == null) Wearable.getMessageClient(app).addListener(l, Uri.parse("wear://*${Air2Wrist.GLANCE}"), MessageClient.FILTER_LITERAL)
        try {
            var tries = 0
            while (true) {
                val ok = send(Air2Wrist.HELLO, byteArrayOf(if (slow()) 0 else 1)); val old = SystemClock.elapsedRealtime() - (_seen.value?.at ?: -60_000L)
                // The phone sends nothing while nothing changes, but it always answers a hello.
                if (ok && old > 20_000 && ++tries > 2) _reach.value = Reach.SILENT else if (old <= 20_000) tries = 0
                delay(if (_reach.value == Reach.ON) 8_000 else 2_500)
            }
        } finally { withContext(NonCancellable) { if (cable == null) Wearable.getMessageClient(app).removeListener(l); send(Air2Wrist.BYE) } }
    }

    /** Several people could look at the way at the same moment, but only one phone is paired: the first that is near. */
    suspend fun send(path: String, data: ByteArray = ByteArray(0)): Boolean = withContext(Dispatchers.IO) {
        if (cable != null) return@withContext cable.send(path, data).also { if (!it) _reach.value = Reach.NO_PHONE }
        try {
            val id = phone ?: Wearable.getCapabilityClient(app).getCapability(Air2Wrist.PHONE, CapabilityClient.FILTER_REACHABLE).await().nodes.let { l -> l.firstOrNull { it.isNearby } ?: l.firstOrNull() }?.id
            if (id == null) { _reach.value = if (Wearable.getNodeClient(app).connectedNodes.await().isEmpty()) Reach.NO_PHONE else Reach.NO_APP; return@withContext false }
            phone = id; Wearable.getMessageClient(app).sendMessage(id, path, data).await(); true
        } catch (e: CancellationException) { throw e } catch (e: Exception) { phone = null; _reach.value = Reach.NO_PHONE; Log.i("NearlyThere", "phone: ${e.message}"); false }
    }
}

/** What reaches the watch while its app is closed: a trip begins or ends, and the feel of the next turn. */
class Wake : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) = heard(application as Watch, e.path, e.data)

    companion object {
        private const val ID = 1; private const val CHANNEL = "trip"
        fun heard(app: Watch, path: String, data: ByteArray) {
            when (path) {
                Air2Wrist.BEGIN -> show(app)
                Air2Wrist.END -> NotificationManagerCompat.from(app).cancel(ID)
                Air2Wrist.OPEN -> if (BuildConfig.TRIAL) app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Air2Wrist.LINK)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Air2Wrist.BUZZ -> Buzz.entries.getOrNull(data.firstOrNull()?.toInt() ?: -1)?.let { feel(app, it) }
            }
        }

        /** Puts the app on the watch face for the length of the trip, one tap away. */
        private fun show(app: Watch) {
            val m = NotificationManagerCompat.from(app); val c = app.line.words()
            if (!m.areNotificationsEnabled()) return
            app.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.channel), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(app, 0, Intent(app, WatchActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT); val icon = Look.drawable.ic_stat; val text = c.getString(R.string.on_the_way)
            // Should the phone go silent, the note goes away by itself after the longest possible meetup.
            val n = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(icon).setContentTitle(c.getString(R.string.app_name)).setContentText(text).setContentIntent(open).setOngoing(true).setCategory(NotificationCompat.CATEGORY_NAVIGATION).setTimeoutAfter(Times.LIFE + Times.EXTENSION)
            OngoingActivity.Builder(app, ID, n).setStaticIcon(icon).setTouchIntent(open).setStatus(Status.Builder().addTemplate(text).build()).build().apply(app)
            try { m.notify(ID, n.build()) } catch (e: SecurityException) { Log.i("NearlyThere", "no notification: ${e.message}") }
        }

        private fun feel(c: Context, b: Buzz) {
            Log.i("NearlyThere", "buzz $b")
            val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
            val e = VibrationEffect.createWaveform(b.times, b.strengths, -1)
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
            else @Suppress("DEPRECATION") v.vibrate(e, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
    }
}
