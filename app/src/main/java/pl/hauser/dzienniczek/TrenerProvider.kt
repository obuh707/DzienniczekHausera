package pl.hauser.dzienniczek

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import pl.hauser.analysis.MetricsCodec
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Wyniki dla aplikacji Lepszy Trener (tylko odczyt): wiersze czas, klucz, wartość, jednostka. */
class TrenerProvider : ContentProvider() {

    private fun fill(from: Long, out: MatrixCursor) {
        val zone = ZoneId.systemDefault()
        val db = (context!!.applicationContext as DiaryApp).database.openHelper.readableDatabase
        val day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate().toString()
        db.query("SELECT date, slot, state FROM diary_entries WHERE date >= ?", arrayOf<Any?>(day)).use { c ->
            while (c.moveToNext()) {
                val slot = c.getInt(1)
                val t = LocalDate.parse(c.getString(0)).atTime(slot / 2, slot % 2 * 30).atZone(zone).toInstant().toEpochMilli()
                if (t >= from) out.addRow(arrayOf<Any?>(t, "stan:" + c.getString(2), null, ""))
            }
        }
        db.query("SELECT at, type FROM diary_events WHERE at >= ? AND type IN ('fall', 'freeze')", arrayOf<Any?>(from)).use { c ->
            while (c.moveToNext()) out.addRow(arrayOf<Any?>(c.getLong(0), "zdarzenie:" + c.getString(1), null, ""))
        }
        db.query("SELECT takenAt, metrics FROM motion_results WHERE testType = 'tug' AND takenAt >= ?", arrayOf<Any?>(from)).use { c ->
            while (c.moveToNext()) MetricsCodec.decode(c.getString(1))["totalS"]?.let { out.addRow(arrayOf<Any?>(c.getLong(0), "tug", it, "s")) }
        }
    }

    /** Dostęp ma tylko Lepszy Trener – sprawdzamy nazwę pakietu i podpis wywołującego. */
    private fun callerAllowed(): Boolean {
        val pm = context?.packageManager ?: return false
        if (callingPackage != TRAINER) return false
        return pm.hasSigningCertificate(TRAINER, TRAINER_CERT.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), PackageManager.CERT_INPUT_SHA256)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        if (!callerAllowed()) throw SecurityException("Brak dostępu")
        val out = MatrixCursor(arrayOf("time", "key", "value", "unit"))
        fill(uri.getQueryParameter("from")?.toLongOrNull() ?: 0L, out)
        return out
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private companion object {
        const val TRAINER = "pl.lepszytrener"
        const val TRAINER_CERT = "979671343136557fcee35f3a11105acdee02f444fb0a2bee3827e2e7c668ef74"
    }
}
