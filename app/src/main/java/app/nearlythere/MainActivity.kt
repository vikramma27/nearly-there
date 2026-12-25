package app.nearlythere

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.nearlythere.ui.Look
import app.nearlythere.ui.Welcome
import app.nearlythere.ui.Home

class MainActivity : ComponentActivity() {
    override fun onCreate(saved: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(saved)
        val me = (application as NearlyThere).me
        setContent {
            Look {
                val name by me.name.collectAsState()
                name?.let { Home(it) } ?: Welcome(me::start)
            }
        }
    }
}
