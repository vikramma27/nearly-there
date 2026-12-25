package app.nearlythere

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.nearlythere.engine.Alert
import app.nearlythere.engine.Eta

/** What the app says outside its own screen. Everything here is also said inside the app, for people who do not allow notifications. */
class Notices(private val c: Context) {
    private val m = NotificationManagerCompat.from(c)
    private val words get() = Me.words(c)
    val allowed get() = m.areNotificationsEnabled()

    private fun channels() {
        val w = words
        c.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(TRIP, w.getString(R.string.channel_trip), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(GUIDE, w.getString(R.string.channel_guide), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(NEWS, w.getString(R.string.channel_news), NotificationManager.IMPORTANCE_HIGH),
        ))
    }

    private fun open() = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun tap(action: String) = PendingIntent.getService(c, action.hashCode(), Intent(c, TripService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
    private fun base(channel: String) = NotificationCompat.Builder(c, channel).setSmallIcon(app.nearlythere.look.R.drawable.ic_stat).setColor(0xFF17153B.toInt()).setContentIntent(open())

    /** Stays for as long as the position is shared, and says so. */
    fun trip(friend: String, sharing: Boolean, mine: Eta?, theirs: Int?): android.app.Notification {
        channels()
        val w = words
        val parts = listOfNotNull(mine?.let { w.getString(R.string.you_in, say(w, it)) }, theirs?.let { w.getString(R.string.friend_in, friend, say(w, Eta(it))) })
        return base(TRIP).setContentTitle(if (sharing) w.getString(R.string.sharing_with, friend) else w.getString(R.string.waiting_not_sharing, friend))
            .setContentText(parts.joinToString(" · ").ifEmpty { w.getString(R.string.sharing_until) }).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setCategory(NotificationCompat.CATEGORY_NAVIGATION).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .apply { if (sharing) { addAction(R.drawable.i_stop, w.getString(R.string.stop_sharing), tap(TripService.STOP)); addAction(R.drawable.i_check, w.getString(R.string.im_here), tap(TripService.HERE)) } }.build()
    }

    /** Stays for as long as the directions run. Null while they are being worked out. */
    fun guiding(next: String?): android.app.Notification {
        channels()
        val w = words; val end = PendingIntent.getService(c, 77, Intent(c, GuideService::class.java).setAction(GuideService.STOP), PendingIntent.FLAG_IMMUTABLE)
        return base(GUIDE).setContentTitle(next ?: w.getString(R.string.g_preparing)).setContentText(w.getString(R.string.g_notice)).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setCategory(NotificationCompat.CATEGORY_NAVIGATION).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.i_close, w.getString(R.string.g_end), end).build()
    }

    @SuppressLint("MissingPermission")
    fun say(s: Session.Said) {
        if (!allowed) return
        channels()
        m.notify(s.alert.ordinal + 10, base(NEWS).setContentTitle(text(words, s)).setAutoCancel(true).setTimeoutAfter(30 * 60_000).setPriority(NotificationCompat.PRIORITY_HIGH).build())
    }
    fun clear() { for (a in Alert.entries) m.cancel(a.ordinal + 10) }

    companion object {
        const val TRIP = "trip"; const val NEWS = "news"; const val GUIDE = "guide"

        fun say(c: Context, e: Eta): String {
            if (e.here) return c.getString(R.string.here)
            val m = e.minutes
            val t = if (m < 60) c.getString(R.string.minutes, m) else if (m % 60 == 0) c.getString(R.string.hours, m / 60) else c.getString(R.string.hours_minutes, m / 60, m % 60)
            return if (e.rough) c.getString(R.string.about, t) else t
        }

        fun text(c: Context, s: Session.Said): String = when (s.alert) {
            Alert.JOINED -> c.getString(R.string.said_joined, s.friend)
            Alert.SETTLED -> c.getString(R.string.said_settled, s.place ?: "")
            Alert.REOPENED -> c.getString(R.string.said_reopened)
            Alert.SET_OFF -> c.getString(R.string.said_set_off, s.friend)
            Alert.NEAR -> c.getString(R.string.said_near, s.friend)
            Alert.ARRIVED -> c.getString(R.string.said_arrived, s.friend)
            Alert.STOPPED -> c.getString(R.string.said_stopped, s.friend)
            Alert.NO_PERMISSION -> c.getString(R.string.said_no_permission, s.friend)
            Alert.OFFLINE -> c.getString(R.string.said_offline, s.friend)
            Alert.BACK -> c.getString(R.string.said_back, s.friend)
            Alert.EXPIRING -> c.getString(R.string.said_expiring)
            Alert.EXTENDED -> c.getString(R.string.said_extended)
        }
    }
}
