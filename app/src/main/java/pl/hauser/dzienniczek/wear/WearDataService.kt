package pl.hauser.dzienniczek.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import pl.hauser.analysis.MotionPayload
import pl.hauser.analysis.RotationPayload
import pl.hauser.dzienniczek.DiaryApp

/**
 * Odbiera zapisy testów z zegarka (MessageClient): obracanie dłoni i testy ruchu.
 * System uruchamia tę usługę sam, także gdy aplikacja na telefonie jest zamknięta.
 */
class WearDataService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val repo = (application as DiaryApp).repository
        // onMessageReceived działa już w wątku w tle, więc krótkie blokowanie jest tu dopuszczalne.
        when (event.path) {
            RotationPayload.PATH -> RotationPayload.decode(event.data)?.let { runBlocking { repo.saveRotation(it) } }
            MotionPayload.PATH -> MotionPayload.decode(event.data)?.let { runBlocking { repo.saveMotion(it) } }
        }
    }
}
