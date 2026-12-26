package app.nearlythere

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class NearlyThere : Application() {
    val me by lazy { Me(this) }
    val data by lazy { Data(this) }
    val live by lazy { Live(this) }
    val cloud by lazy { Cloud(this) }
    val where by lazy { Where(this) }
    val notices by lazy { Notices(this) }
    val guide by lazy { Guide(this) }
    val wrist by lazy { Wrist(this) }
    val session by lazy {
        Session(this).also { s -> CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch { s.said.collect { if (!visible) notices.say(it) } }; wrist.follow(s) }
    }

    /** A code from an invite link that the person has just tapped. */
    val invited = MutableStateFlow<String?>(null)
    /** While the app is on the screen it says things there, else in a notification. */
    var visible = false

    override fun onCreate() { super.onCreate(); still() }
    private fun still() = kotlin.concurrent.thread(isDaemon = true) {
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        while (true) {
            val alive = java.util.concurrent.CountDownLatch(1); val t = System.nanoTime(); h.postAtFrontOfQueue { alive.countDown() }
            while (!alive.await(700, java.util.concurrent.TimeUnit.MILLISECONDS)) android.util.Log.i("NearlyThere", "STILL ${(System.nanoTime() - t) / 1_000_000} ms: " + android.os.Looper.getMainLooper().thread.stackTrace.take(14).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" })
            Thread.sleep(150)
        }
    }
}
