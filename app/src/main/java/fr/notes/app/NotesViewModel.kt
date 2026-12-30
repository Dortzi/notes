package fr.notes.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

enum class SwipeAction(val label: String) { DELETE("Supprimer"), PIN("Épingler"), NONE("Aucune") }

data class Note(
    val id: Long,
    val title: String = "",
    val body: String = "",
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val format: List<Int> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000

class NotesViewModel(app: Application) : AndroidViewModel(app) {
    private val file = AtomicFile(File(app.filesDir, "notes.json"))
    private val writer = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val resolver = app.contentResolver
    private val saveCount = AtomicInteger()

    var backupStatus by mutableStateOf<String?>(null)
        private set

    // Vrai si une note enregistrée n'avait pas encore de date de création.
    private var needsSave = false

    var notes by mutableStateOf(load())
        private set

    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var doneToBottom by mutableStateOf(settings.getBoolean("doneToBottom", false))
        private set

    var swipeLeft by mutableStateOf(loadSwipe("swipeLeft", SwipeAction.DELETE))
        private set
    var swipeRight by mutableStateOf(loadSwipe("swipeRight", SwipeAction.PIN))
        private set

    private fun loadSwipe(key: String, default: SwipeAction) =
        SwipeAction.entries.find { it.name == settings.getString(key, null) } ?: default

    fun updateSwipeLeft(action: SwipeAction) {
        swipeLeft = action
        settings.edit().putString("swipeLeft", action.name).apply()
    }

    fun updateSwipeRight(action: SwipeAction) {
        swipeRight = action
        settings.edit().putString("swipeRight", action.name).apply()
    }

    var backupFolder by mutableStateOf(loadFolder())
        private set

    /** Dossier de sauvegarde, seulement si l'application a encore le droit d'y écrire. */
    private fun loadFolder(): Uri? {
        val saved = settings.getString("backupFolder", null) ?: return null
        return resolver.persistedUriPermissions
            .find { it.uri.toString() == saved && it.isWritePermission }?.uri
    }

    /** Récupère d'abord la sauvegarde déjà présente, pour ne jamais l'écraser. */
    fun chooseBackupFolder(folder: Uri) {
        resolver.takePersistableUriPermission(
            folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        backupStatus = "Lecture du dossier…"
        writer.execute {
            val saved = runCatching {
                findBackup(resolver, folder)?.let { parse(readText(resolver, it)) } ?: emptyList()
            }
            main.post {
                saved.onSuccess {
                    backupFolder = folder
                    settings.edit().putString("backupFolder", folder.toString()).apply()
                    backupStatus = null
                    save(merge(notes, it))
                    purge()
                }.onFailure {
                    backupStatus = "Sauvegarde existante illisible : rien n'a été modifié."
                }
            }
        }
    }

    fun restoreFrom(source: Uri) {
        writer.execute {
            val saved = runCatching { parse(readText(resolver, source)) }
            main.post {
                saved.onSuccess {
                    save(merge(notes, it))
                    purge()
                    backupStatus = "Notes récupérées."
                }.onFailure { backupStatus = "Ce fichier n'est pas une sauvegarde lisible." }
            }
        }
    }

    fun updateDoneToBottom(enabled: Boolean) {
        doneToBottom = enabled
        settings.edit().putBoolean("doneToBottom", enabled).apply()
    }

    init {
        // Enregistre tout de suite les dates ajoutées, pour qu'elles ne changent plus.
        if (needsSave) save(notes)
        purge()
    }

    fun get(id: Long) = notes.find { it.id == id }

    fun create(): Long {
        val note = Note(id = System.currentTimeMillis())
        save(notes + note)
        return note.id
    }

    fun edit(id: Long, title: String, body: String, format: List<Int>) =
        change(id) { it.copy(title = title, body = body, format = format, updatedAt = System.currentTimeMillis()) }

    fun togglePin(id: Long) = change(id) { it.copy(pinned = !it.pinned) }
    fun trash(id: Long) = change(id) { it.copy(deletedAt = System.currentTimeMillis(), pinned = false) }
    fun trashAll(ids: Set<Long>) {
        val now = System.currentTimeMillis()
        save(notes.map { if (it.id in ids) it.copy(deletedAt = now, pinned = false) else it })
    }
    fun emptyTrash() = save(notes.filter { it.deletedAt == null })
    fun restore(id: Long) = change(id) { it.copy(deletedAt = null) }
    fun deleteForever(id: Long) = save(notes.filterNot { it.id == id })

    fun discardIfBlank(id: Long) {
        val n = get(id) ?: return
        if (n.title.isBlank() && n.body.isBlank()) deleteForever(id)
    }

    fun purge() {
        val limit = System.currentTimeMillis() - RETENTION_MS
        val kept = notes.filter { it.deletedAt == null || it.deletedAt > limit }
        if (kept.size != notes.size) save(kept)
    }

    private fun change(id: Long, transform: (Note) -> Note) =
        save(notes.map { if (it.id == id) transform(it) else it })

    private fun save(list: List<Note>) {
        notes = list
        val folder = backupFolder
        val number = saveCount.incrementAndGet()
        writer.execute {
            val content = toJson(list)
            val out = file.startWrite()
            try {
                out.write(content.toByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
            }
            // Pendant la frappe, seule la version la plus récente est copiée dans le dossier.
            if (folder != null && number == saveCount.get()) {
                val ok = runCatching { writeBackup(resolver, folder, content) }.isSuccess
                main.post {
                    backupStatus = if (ok) null else "La dernière sauvegarde dans le dossier a échoué."
                }
            }
        }
    }

    private fun toJson(list: List<Note>): String {
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject()
                .put("id", it.id).put("title", it.title).put("body", it.body)
                .put("pinned", it.pinned).put("updatedAt", it.updatedAt)
                .put("createdAt", it.createdAt)
                .put("deletedAt", it.deletedAt ?: JSONObject.NULL)
                .put("format", JSONArray(it.format)))
        }
        return array.toString()
    }

    private fun load(): List<Note> {
        val text = try {
            file.readFully().decodeToString()
        } catch (e: java.io.FileNotFoundException) {
            return emptyList()
        }
        return parse(text)
    }

    private fun parse(text: String): List<Note> {
        val array = JSONArray(text)
        val now = System.currentTimeMillis()
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val codes = o.optJSONArray("format")
            var body = o.getString("body")
            val format = MutableList(body.length) { j -> codes?.optInt(j, DEFAULT_FORMAT) ?: DEFAULT_FORMAT }
            // Migration : les anciennes tâches séparées deviennent des lignes à la fin du texte.
            val old = o.optJSONArray("todos")
            for (j in 0 until (old?.length() ?: 0)) {
                val t = old!!.getJSONObject(j)
                val marker = if (t.getBoolean("checked")) DONE else TODO
                val line = (if (body.isEmpty()) "" else "\n") + marker + t.getString("text")
                body += line
                repeat(line.length) { format.add(DEFAULT_FORMAT) }
            }
            if (!o.has("createdAt")) needsSave = true
            Note(
                o.getLong("id"), o.getString("title"), body,
                o.getBoolean("pinned"), o.getLong("updatedAt"),
                if (o.isNull("deletedAt")) null else o.getLong("deletedAt"),
                format,
                createdAt = o.optLong("createdAt", now),
            )
        }
    }
}
