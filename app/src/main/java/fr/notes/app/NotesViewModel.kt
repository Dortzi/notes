package fr.notes.app

import android.app.Application
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

data class TodoItem(
    val id: Long = System.currentTimeMillis(),
    val text: String = "",
    val checked: Boolean = false,
)

data class Note(
    val id: Long,
    val title: String = "",
    val body: String = "",
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val format: List<Int> = emptyList(),
    val todos: List<TodoItem> = emptyList(),
)

const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000

class NotesViewModel(app: Application) : AndroidViewModel(app) {
    private val file = AtomicFile(File(app.filesDir, "notes.json"))
    private val writer = Executors.newSingleThreadExecutor()

    var notes by mutableStateOf(load())
        private set

    init { purge() }

    fun get(id: Long) = notes.find { it.id == id }

    fun create(): Long {
        val note = Note(id = System.currentTimeMillis())
        save(notes + note)
        return note.id
    }

    fun edit(id: Long, title: String, body: String, format: List<Int>) =
        change(id) { it.copy(title = title, body = body, format = format, updatedAt = System.currentTimeMillis()) }

    fun addTodo(noteId: Long): Long {
        val todo = TodoItem()
        change(noteId) { it.copy(todos = it.todos + todo, updatedAt = System.currentTimeMillis()) }
        return todo.id
    }

    fun addTodoFromLine(noteId: Long, text: String, body: String, format: List<Int>) {
        change(noteId) { n ->
            n.copy(
                body = body,
                format = format,
                todos = n.todos + TodoItem(text = text),
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    fun editTodo(noteId: Long, todoId: Long, text: String) =
        change(noteId) { n ->
            n.copy(todos = n.todos.map { if (it.id == todoId) it.copy(text = text) else it },
                updatedAt = System.currentTimeMillis())
        }

    fun toggleTodo(noteId: Long, todoId: Long) =
        change(noteId) { n ->
            n.copy(todos = n.todos.map { if (it.id == todoId) it.copy(checked = !it.checked) else it },
                updatedAt = System.currentTimeMillis())
        }

    fun deleteTodo(noteId: Long, todoId: Long) =
        change(noteId) { n ->
            n.copy(todos = n.todos.filterNot { it.id == todoId }, updatedAt = System.currentTimeMillis())
        }

    fun togglePin(id: Long) = change(id) { it.copy(pinned = !it.pinned) }
    fun trash(id: Long) = change(id) { it.copy(deletedAt = System.currentTimeMillis(), pinned = false) }
    fun restore(id: Long) = change(id) { it.copy(deletedAt = null) }
    fun deleteForever(id: Long) = save(notes.filterNot { it.id == id })

    fun discardIfBlank(id: Long) {
        val n = get(id) ?: return
        if (n.title.isBlank() && n.body.isBlank() && n.todos.isEmpty()) deleteForever(id)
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
        writer.execute {
            val array = JSONArray()
            list.forEach {
                val todos = JSONArray()
                it.todos.forEach { t ->
                    todos.put(JSONObject()
                        .put("id", t.id).put("text", t.text).put("checked", t.checked))
                }
                array.put(JSONObject()
                    .put("id", it.id).put("title", it.title).put("body", it.body)
                    .put("pinned", it.pinned).put("updatedAt", it.updatedAt)
                    .put("deletedAt", it.deletedAt ?: JSONObject.NULL)
                    .put("format", JSONArray(it.format))
                    .put("todos", todos))
            }
            val out = file.startWrite()
            try {
                out.write(array.toString().toByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
            }
        }
    }

    private fun load(): List<Note> {
        val text = try {
            file.readFully().decodeToString()
        } catch (e: java.io.FileNotFoundException) {
            return emptyList()
        }
        val array = JSONArray(text)
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val codes = o.optJSONArray("format")
            val todoArray = o.optJSONArray("todos")
            val todos = if (todoArray != null) {
                List(todoArray.length()) { j ->
                    val t = todoArray.getJSONObject(j)
                    TodoItem(t.getLong("id"), t.getString("text"), t.getBoolean("checked"))
                }
            } else emptyList()
            Note(
                o.getLong("id"), o.getString("title"), o.getString("body"),
                o.getBoolean("pinned"), o.getLong("updatedAt"),
                if (o.isNull("deletedAt")) null else o.getLong("deletedAt"),
                List(o.getString("body").length) { j -> codes?.optInt(j, DEFAULT_FORMAT) ?: DEFAULT_FORMAT },
                todos,
            )
        }
    }
}
