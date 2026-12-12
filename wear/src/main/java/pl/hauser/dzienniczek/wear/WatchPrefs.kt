package pl.hauser.dzienniczek.wear

import android.content.Context

/** Ustawienia zegarka: na której ręce jest noszony (ważne przy objawach asymetrycznych). */
class WatchPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)

    var leftHand: Boolean
        get() = prefs.getBoolean("left_hand", true)
        set(v) = prefs.edit().putBoolean("left_hand", v).apply()
}
