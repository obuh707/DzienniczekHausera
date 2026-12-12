package pl.hauser.dzienniczek.wear

import android.content.Context
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import pl.hauser.analysis.RotationPayload

/** Wysyłka zapisu testu do telefonu przez Wearable MessageClient. */
object PhoneLink {
    /** true, jeśli przynajmniej jeden połączony telefon przyjął wiadomość. */
    suspend fun send(context: Context, payload: ByteArray, path: String = RotationPayload.PATH): Boolean = try {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        val messages = Wearable.getMessageClient(context)
        var delivered = false
        for (node in nodes) {
            messages.sendMessage(node.id, path, payload).await()
            delivered = true
        }
        delivered
    } catch (e: Exception) {
        false
    }
}
