package fr.notes.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TextRange
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin as PinOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private val colors = lightColorScheme(
    primary = Color(0xFF1F5C4A), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE9DC), onPrimaryContainer = Color(0xFF0B2E23),
    background = Color(0xFFF4F7F6), surface = Color(0xFFF4F7F6),
    surfaceContainerHighest = Color.White,
)

class MainActivity : ComponentActivity() {
    private val vm: NotesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme = colors) { App(vm) } }
    }

    override fun onResume() {
        super.onResume()
        vm.purge()
    }
}

@Composable
fun App(vm: NotesViewModel) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var inTrash by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val note = editing?.let { vm.get(it) }

    when {
        note?.deletedAt != null -> Viewer(vm, note) { editing = null }
        note != null -> Editor(vm, note) { vm.discardIfBlank(note.id); editing = null }
        inTrash -> Trash(vm, { editing = it }) { inTrash = false }
        else -> NoteList(vm, query, { query = it }, { editing = it }, { inTrash = true })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteList(
    vm: NotesViewModel, query: String, onQuery: (String) -> Unit,
    onOpen: (Long) -> Unit, onTrash: () -> Unit,
) {
    val shown = vm.notes
        .filter { it.deletedAt == null }
        .filter { it.title.contains(query, true) || it.body.contains(query, true) }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Notes") }, actions = {
                IconButton(onClick = onTrash) { Icon(Icons.Default.Delete, "Supprimés récemment") }
            })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onOpen(vm.create()) }) {
                Icon(Icons.Default.Add, "Nouvelle note")
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query, onValueChange = onQuery,
                placeholder = { Text("Rechercher") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Default.Close, "Effacer la recherche")
                    }
                },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            if (shown.isEmpty()) {
                Text(
                    if (query.isEmpty()) "Aucune note. Touchez + pour en créer une."
                    else "Aucune note ne correspond.",
                    Modifier.padding(vertical = 24.dp),
                )
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp),
            ) {
                items(shown, key = { it.id }) { n ->
                    NoteCard(n, onClick = { onOpen(n.id) }) {
                        IconButton(onClick = { vm.togglePin(n.id) }) { PinIcon(n.pinned) }
                        IconButton(onClick = { vm.trash(n.id) }) {
                            Icon(Icons.Default.Delete, "Supprimer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PinIcon(pinned: Boolean) = Icon(
    if (pinned) Icons.Filled.PushPin else Icons.Outlined.PinOutline,
    if (pinned) "Désépingler" else "Épingler",
)

@Composable
fun NoteCard(note: Note, onClick: () -> Unit, extra: String? = null, actions: @Composable RowScope.() -> Unit) {
    val done = note.todos.count { it.checked }
    val total = note.todos.size
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp)) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(note.title.ifBlank { "Sans titre" }, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note.body.isNotBlank()) Text(note.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (total > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (done == total) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            null, modifier = Modifier.size(14.dp),
                            tint = if (done == total) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("$done/$total tâche${if (total > 1) "s" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (extra != null) Text(extra, style = MaterialTheme.typography.labelSmall)
            }
            actions()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Editor(vm: NotesViewModel, note: Note, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val clear = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    )
    var value by remember(note.id) { mutableStateOf(TextFieldValue(note.body)) }
    var typing by remember(note.id) { mutableIntStateOf(note.format.lastOrNull() ?: DEFAULT_FORMAT) }
    val selection = value.selection
    val selected = if (selection.collapsed) emptyList()
                   else note.format.subList(selection.min, selection.max)

    fun apply(transform: (Int) -> Int) {
        if (selection.collapsed) typing = transform(typing)
        else vm.edit(note.id, note.title, note.body, note.format.mapIndexed { i, code ->
            if (i >= selection.min && i < selection.max) transform(code) else code
        })
    }

    fun active(flag: Int) =
        if (selected.isEmpty()) typing and flag != 0 else selected.all { it and flag != 0 }

    fun convertCurrentLineToTodo() {
        val text = value.text
        val cursor = selection.min.coerceIn(0, text.length)
        val lineStart = text.substring(0, cursor).lastIndexOf('\n').let { if (it == -1) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', cursor).let { if (it == -1) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val (start, end) = when {
            lineEnd < text.length -> lineStart to lineEnd + 1
            lineStart > 0 -> lineStart - 1 to lineEnd
            else -> 0 to text.length
        }
        val newBody = text.removeRange(start, end)
        val newFormat = note.format.filterIndexed { index, _ -> index !in start until end }
        vm.addTodoFromLine(note.id, line, newBody, newFormat)
        value = TextFieldValue(newBody, TextRange(start.coerceAtMost(newBody.length)))
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {},
            navigationIcon = {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
            },
            actions = {
                IconButton(onClick = { vm.togglePin(note.id) }) { PinIcon(note.pinned) }
                IconButton(onClick = { vm.trash(note.id); onClose() }) {
                    Icon(Icons.Default.Delete, "Supprimer")
                }
            },
        )
    }) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            TextField(
                value = note.title, onValueChange = { vm.edit(note.id, it, note.body, note.format) },
                placeholder = { Text("Titre") }, textStyle = MaterialTheme.typography.headlineSmall,
                colors = clear, modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = value,
                onValueChange = { new ->
                    if (new.text != value.text) {
                        vm.edit(note.id, note.title, new.text,
                            shiftFormat(value.text, new, note.format, typing))
                    } else if (new.selection != value.selection) {
                        val i = (new.selection.min - 1).coerceAtLeast(0)
                        typing = note.format.getOrElse(i) { typing }
                    }
                    value = new
                },
                visualTransformation = { text ->
                    TransformedText(styled(text.text, note.format), OffsetMapping.Identity)
                },
                textStyle = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified),
                placeholder = { Text("Écrivez ici") }, colors = clear,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            TodoList(vm, note)
            FormatBar(
                active = ::active,
                size = sizeOf(selected.firstOrNull() ?: typing),
                onToggle = { flag ->
                    val on = !active(flag)
                    apply { if (on) it or flag else it and flag.inv() }
                },
                onSize = { s -> apply { withSize(it, s) } },
                onAddTodo = ::convertCurrentLineToTodo,
            )
        }
    }
}

@Composable
fun TodoList(vm: NotesViewModel, note: Note) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        note.todos.forEach { todo ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { vm.toggleTodo(note.id, todo.id) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        if (todo.checked) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = if (todo.checked) "Cochée" else "Non cochée",
                        tint = if (todo.checked) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextField(
                    value = todo.text,
                    onValueChange = { vm.editTodo(note.id, todo.id, it) },
                    placeholder = { Text("Nouvelle tâche", style = MaterialTheme.typography.bodyMedium) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (todo.checked) TextDecoration.LineThrough else null,
                        color = if (todo.checked) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                IconButton(
                    onClick = { vm.deleteTodo(note.id, todo.id) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.Close, "Supprimer la tâche", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Trash(vm: NotesViewModel, onOpen: (Long) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var toDelete by remember { mutableStateOf<Long?>(null) }
    val deleted = vm.notes.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Supprimés récemment") }, navigationIcon = {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
        })
    }) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(if (deleted.isEmpty()) "La corbeille est vide."
                     else "Les notes sont effacées définitivement après 30 jours.")
            }
            items(deleted, key = { it.id }) { n ->
                val left = n.deletedAt!! + RETENTION_MS - System.currentTimeMillis()
                val days = ceil(left / 86_400_000.0).toInt()
                NoteCard(n, onClick = { onOpen(n.id) }, extra = "Jours restants : $days") {
                    IconButton(onClick = { vm.restore(n.id) }) {
                        Icon(Icons.Default.Restore, "Restaurer")
                    }
                    IconButton(onClick = { toDelete = n.id }) {
                        Icon(Icons.Default.DeleteForever, "Supprimer définitivement")
                    }
                }
            }
        }
    }

    toDelete?.let { id ->
        ConfirmDelete(onCancel = { toDelete = null }) { vm.deleteForever(id); toDelete = null }
    }
}

@Composable
fun ConfirmDelete(onCancel: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onCancel,
    title = { Text("Supprimer définitivement ?") },
    text = { Text("Cette note ne pourra pas être récupérée.") },
    confirmButton = { TextButton(onClick = onConfirm) { Text("Supprimer") } },
    dismissButton = { TextButton(onClick = onCancel) { Text("Annuler") } },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Viewer(vm: NotesViewModel, note: Note, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Note supprimée") },
            navigationIcon = {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
            },
            actions = {
                IconButton(onClick = { vm.restore(note.id); onClose() }) {
                    Icon(Icons.Default.Restore, "Restaurer")
                }
                IconButton(onClick = { confirm = true }) {
                    Icon(Icons.Default.DeleteForever, "Supprimer définitivement")
                }
            },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Text(note.title.ifBlank { "Sans titre" }, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            Text(styled(note.body, note.format),
                style = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified))
        }
    }
    if (confirm) ConfirmDelete(onCancel = { confirm = false }) {
        vm.deleteForever(note.id); onClose()
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun FormatBar(
    active: (Int) -> Boolean,
    size: Int,
    onToggle: (Int) -> Unit,
    onSize: (Int) -> Unit,
    onAddTodo: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf(BOLD to "G", ITALIC to "I", UNDERLINE to "S", STRIKE to "ab").forEach { (flag, label) ->
            FilledIconToggleButton(checked = active(flag), onCheckedChange = { onToggle(flag) }) {
                Text(styled(label, List(label.length) { flag or DEFAULT_FORMAT }))
            }
        }
        IconButton(onClick = onAddTodo) {
            Icon(Icons.Outlined.RadioButtonUnchecked, "Ajouter une tâche")
        }
        Box {
            TextButton(onClick = { menu = true }) { Text("Taille $size") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf(12, 14, 16, 20, 24, 32).forEach { value ->
                    DropdownMenuItem(text = { Text("$value") }, onClick = { onSize(value); menu = false })
                }
            }
        }
    }
}
