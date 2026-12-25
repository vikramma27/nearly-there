package app.nearlythere

import android.app.Application

class NearlyThere : Application() {
    val me by lazy { Me(this) }
}
