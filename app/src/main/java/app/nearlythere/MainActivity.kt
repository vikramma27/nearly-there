package app.nearlythere

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import app.nearlythere.engine.Invite
import app.nearlythere.ui.App
import app.nearlythere.ui.Look
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val nt get() = application as NearlyThere

    override fun attachBaseContext(c: Context) = super.attachBaseContext(Me.words(c))

    override fun onCreate(savedInstanceState: Bundle?) {
        // The top of every screen is the night picture, so the clock and signs up there are always light.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) invite(intent)
        setContent { Look { App(nt) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); invite(intent) }
    private fun invite(i: Intent?) { i?.data?.toString()?.let(Invite::find)?.let { nt.invited.value = it } }

    override fun onStart() { super.onStart(); nt.visible = true; nt.notices.clear(); lifecycleScope.launch { nt.live.look() } }
    override fun onStop() { nt.visible = false; super.onStop() }
}
