package mr.sedad.exporter

import android.content.ActivityNotFoundException
import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import android.database.sqlite.SQLiteTableLockedException
import org.json.JSONException
import java.io.IOException

internal class StorageConfigurationException : IllegalStateException()

/** Stable, local codes only. Exception messages/SQL/transaction values must not be displayed or logged. */
internal object StorageDiagnostics {
    data class Failure(val code:String, val explanation:String) {
        fun display() = "$code — $explanation"
    }

    fun describe(error:Exception):Failure = when(error) {
        is StorageConfigurationException -> Failure("DB-CONFIG","Configuration ou métadonnées SQLite invalides.")
        is SQLiteFullException -> Failure("DB-FULL","Stockage plein. Libérez de l’espace sans effacer les données de Sedad Exporter.")
        is SQLiteDatabaseCorruptException -> Failure("DB-CORRUPT","Base locale endommagée. Ne désinstallez pas l’application ; aucune suppression automatique n’est demandée.")
        is SQLiteCantOpenDatabaseException -> Failure("DB-OPEN","Impossible d’ouvrir la base privée de l’application.")
        is SQLiteReadOnlyDatabaseException -> Failure("DB-READONLY","Base accessible seulement en lecture. Essayez d’exporter les données existantes.")
        is SQLiteDatabaseLockedException, is SQLiteTableLockedException -> Failure("DB-LOCK","Base occupée. Réessayez dans quelques instants.")
        is SQLiteDiskIOException -> Failure("DB-IO","Erreur d’entrée/sortie de la base locale.")
        is JSONException -> Failure("DB-DATA","Un enregistrement local est illisible. Aucune réparation destructive n’est lancée.")
        is SQLiteException -> Failure("DB-SQL","Échec d’une opération SQLite.")
        is ActivityNotFoundException -> Failure("UI-ACTIVITY","Aucune application compatible pour cette action.")
        is SecurityException -> Failure("SYS-ACCESS","Android a refusé l’accès demandé.")
        is IOException -> Failure("FILE-IO","Impossible de lire ou d’écrire le fichier demandé.")
        else -> Failure("APP-ERROR","Erreur interne. Relancez le diagnostic et indiquez ce code au support.")
    }

    fun captureMessage(error:Exception):String = "Collecte suspendue — " + describe(error).display()
}
