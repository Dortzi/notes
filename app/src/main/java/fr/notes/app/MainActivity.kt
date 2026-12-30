package fr.notes.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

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

    val listState = rememberLazyListState()
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) vm.chooseBackupFolder(it)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) vm.restoreFrom(it)
    }
    if (settingsOpen) AlertDialog(
        onDismissRequest = { settingsOpen = false },
        title = { Text("Paramètres") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            SwipeSetting("Glisser vers la gauche", vm.swipeLeft, vm::updateSwipeLeft)
            SwipeSetting("Glisser vers la droite", vm.swipeRight, vm::updateSwipeRight)
            Row(
                Modifier.fillMaxWidth().toggleable(
                    value = vm.doneToBottom, role = Role.Switch,
                    onValueChange = vm::updateDoneToBottom,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Déplacer les tâches cochées en bas de la liste", Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Switch(checked = vm.doneToBottom, onCheckedChange = null)
            }
            HorizontalDivider()
            Text("Sauvegarde", fontWeight = FontWeight.SemiBold)
            Text(
                if (vm.backupFolder == null) "Désactivée. Choisissez un dossier pour l'activer."
                else "Activée : les notes sont copiées dans $BACKUP_NAME.",
            )
            OutlinedButton(onClick = { folderPicker.launch(null) }) {
                Text(if (vm.backupFolder == null) "Choisir un dossier" else "Changer de dossier")
            }
            OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                Text("Récupérer depuis un fichier")
            }
            vm.backupStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = { TextButton(onClick = { settingsOpen = false }) { Text("Fermer") } },
    )

    var selectedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    // Seules les notes visibles restent sélectionnées (utile pendant une recherche).
    val selected = shown.map { it.id }.filter { it in selectedIds }.toSet()
    val selecting = selected.isNotEmpty()
    fun toggle(id: Long) {
        selectedIds = (if (id in selected) selected - id else selected + id).toLongArray()
    }
    BackHandler(enabled = selecting) { selectedIds = longArrayOf() }

    Scaffold(
        topBar = {
            if (selecting) TopAppBar(
                title = { Text("${selected.size} sélectionnée${if (selected.size > 1) "s" else ""}") },
                navigationIcon = {
                    IconButton(onClick = { selectedIds = longArrayOf() }) {
                        Icon(Icons.Default.Close, "Annuler la sélection")
                    }
                },
                actions = {
                    IconButton(onClick = { vm.trashAll(selected); selectedIds = longArrayOf() }) {
                        Icon(Icons.Default.Delete, "Supprimer la sélection")
                    }
                },
            )
            else TopAppBar(title = { Text("Notes") }, actions = {
                IconButton(onClick = { settingsOpen = true }) {
                    Icon(Icons.Default.Settings, "Paramètres")
                }
                IconButton(onClick = onTrash) { Icon(Icons.Default.Delete, "Supprimés récemment") }
            })
        },
        floatingActionButton = {
            if (!selecting) FloatingActionButton(onClick = { onOpen(vm.create()) }) {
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
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (query.isEmpty()) "Aucune note" else "Aucune note ne correspond.")
                }
            } else {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp),
                ) {
                    items(shown, key = { it.id }) { n ->
                        SwipeableNote(
                            note = n,
                            left = if (selecting) SwipeAction.NONE else vm.swipeLeft,
                            right = if (selecting) SwipeAction.NONE else vm.swipeRight,
                            onAction = { action ->
                                when (action) {
                                    SwipeAction.DELETE -> vm.trash(n.id)
                                    SwipeAction.PIN -> {
                                        // Épingler : on affiche le haut de la liste. Désépingler : on ne bouge pas.
                                        if (!n.pinned) listState.requestScrollToItem(0)
                                        else listState.requestScrollToItem(
                                            listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset,
                                        )
                                        vm.togglePin(n.id)
                                    }
                                    SwipeAction.NONE -> {}
                                }
                            },
                        ) {
                            NoteCard(
                                n,
                                onClick = { if (selecting) toggle(n.id) else onOpen(n.id) },
                                onLongClick = { toggle(n.id) },
                                selected = n.id in selected,
                                extra = "Modifiée le ${formatDate(n.updatedAt)}",
                            ) {
                                if (selecting) Checkbox(checked = n.id in selected, onCheckedChange = { toggle(n.id) })
                                else {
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
        }
    }
}

private fun formatDate(time: Long) =
    SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE).format(Date(time))

@Composable
fun PinIcon(pinned: Boolean) = Icon(
    if (pinned) Icons.Filled.PushPin else Icons.Outlined.PinOutline,
    if (pinned) "Désépingler" else "Épingler",
)

// Durée de l'animation après le glissement, en millisecondes.
private const val SWIPE_MS = 120

@Composable
fun SwipeableNote(
    note: Note, left: SwipeAction, right: SwipeAction,
    onAction: (SwipeAction) -> Unit, content: @Composable () -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    // Un petit coup rapide suffit aussi à déclencher l'action.
    val flingSpeed = with(LocalDensity.current) { 800.dp.toPx() }
    val drag = rememberDraggableState { delta ->
        offset = (offset + delta).coerceIn(
            if (left == SwipeAction.NONE) 0f else -width.toFloat(),
            if (right == SwipeAction.NONE) 0f else width.toFloat(),
        )
    }

    Box(
        Modifier.onSizeChanged { width = it.width }.draggable(
            state = drag,
            orientation = Orientation.Horizontal,
            enabled = left != SwipeAction.NONE || right != SwipeAction.NONE,
            onDragStopped = { velocity ->
                val farEnough = abs(offset) > width * 0.4f
                val flung = abs(velocity) > flingSpeed && velocity * offset > 0
                if (farEnough || flung) {
                    val action = if (offset > 0) right else left
                    // La carte sort de l'écran, puis l'action s'applique.
                    val target = if (offset > 0) width.toFloat() else -width.toFloat()
                    animate(offset, target, animationSpec = tween(SWIPE_MS)) { value, _ -> offset = value }
                    onAction(action)
                    offset = 0f
                } else {
                    animate(offset, 0f, animationSpec = tween(SWIPE_MS)) { value, _ -> offset = value }
                }
            },
        ),
    ) {
        val action = when {
            offset > 0 -> right
            offset < 0 -> left
            else -> SwipeAction.NONE
        }
        if (action != SwipeAction.NONE) Box(
            Modifier.matchParentSize().clip(CardDefaults.shape)
                .background(
                    if (action == SwipeAction.DELETE) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer
                )
                .padding(horizontal = 24.dp),
            contentAlignment = if (offset > 0) Alignment.CenterStart else Alignment.CenterEnd,
        ) {
            if (action == SwipeAction.DELETE) Icon(Icons.Default.Delete, "Supprimer")
            else PinIcon(note.pinned)
        }
        Box(Modifier.offset { IntOffset(offset.roundToInt(), 0) }) { content() }
    }
}

@Composable
fun SwipeSetting(label: String, action: SwipeAction, onChange: (SwipeAction) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            TextButton(onClick = { menu = true }) { Text(action.label) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                SwipeAction.entries.forEach {
                    DropdownMenuItem(text = { Text(it.label) }, onClick = { onChange(it); menu = false })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteCard(
    note: Note, onClick: () -> Unit, extra: String? = null,
    onLongClick: (() -> Unit)? = null, selected: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    val lines = note.body.lines()
    val done = lines.count { it.startsWith(DONE) }
    val total = done + lines.count { it.startsWith(TODO) }
    Card(
        modifier = Modifier.fillMaxWidth().clip(CardDefaults.shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = if (selected) CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)
                 else CardDefaults.cardColors(),
    ) {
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
    var typing by remember(note.id) { mutableIntStateOf(note.format.firstOrNull() ?: DEFAULT_FORMAT) }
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

    fun update(edit: Edit, selection: TextRange = TextRange(edit.cursor)) {
        vm.edit(note.id, note.title, edit.text, edit.format)
        value = TextFieldValue(edit.text, selection)
    }

    fun toggleTask() = update(
        toggleTaskLine(Edit(value.text, note.format, value.selection.min), typing)
    )

    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    /** Début de la ligne dont le marqueur se trouve sous le doigt, sinon null. */
    fun markerAt(position: Offset): Int? {
        val result = layout ?: return null
        val text = result.layoutInput.text.text
        val line = result.getLineForVerticalPosition(position.y)
        val start = result.getLineStart(line)
        if (start != lineStart(text, start) || !isTaskAt(text, start)) return null
        val box = result.getBoundingBox(start)
        return start.takeIf { position.x <= box.right + box.width / 2 }
    }

    val onMarkerTap by rememberUpdatedState<(Int) -> Unit> { start ->
        val toggled = Edit(toggleChecked(value.text, start), note.format, value.selection.start)
        val result = if (vm.doneToBottom) sinkDone(toggled, start) else toggled
        // Si les lignes ont bougé, la sélection est réduite au curseur.
        update(result, if (result == toggled) value.selection else TextRange(result.cursor))
    }

    var infoOpen by rememberSaveable { mutableStateOf(false) }
    if (infoOpen) NoteInfo(note) { infoOpen = false }

    Scaffold(topBar = {
        TopAppBar(
            title = {},
            navigationIcon = {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
            },
            actions = {
                IconButton(onClick = { infoOpen = true }) { Icon(Icons.Outlined.Info, "Informations") }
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
            val doneColor = MaterialTheme.colorScheme.onSurfaceVariant
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val minHeight = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                BasicTextField(
                    value = value,
                    onValueChange = { new ->
                        if (new.text != value.text) {
                            val typed = Edit(new.text,
                                shiftFormat(value.text, new, note.format, typing), new.selection.start)
                            val result = continueList(value.text, typed, typing)
                            vm.edit(note.id, note.title, result.text, result.format)
                            value = if (result == typed) new
                                    else TextFieldValue(result.text, TextRange(result.cursor))
                        } else {
                            var next = new
                            if (new.selection.collapsed) {
                                val cursor = snapCursor(new.text, new.selection.start)
                                next = new.copy(selection = TextRange(cursor))
                                if (new.selection != value.selection) {
                                    typing = note.format.getOrElse((cursor - 1).coerceAtLeast(0)) { typing }
                                }
                            }
                            value = next
                        }
                    },
                    onTextLayout = { layout = it },
                    visualTransformation = { text ->
                        TransformedText(checklist(text.text, note.format, doneColor), OffsetMapping.Identity)
                    },
                    textStyle = LocalTextStyle.current.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = TextUnit.Unspecified,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { field ->
                        Box {
                            if (value.text.isEmpty()) Text("Écrivez ici", color = doneColor)
                            field()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).padding(16.dp)
                        .pointerInput(note.id) {
                            // Intercepte le toucher sur un marqueur avant le champ de texte.
                            awaitEachGesture {
                                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                                val start = markerAt(down.position) ?: return@awaitEachGesture
                                down.consume()
                                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                                    ?: return@awaitEachGesture
                                up.consume()
                                onMarkerTap(start)
                            }
                        },
                )
            }
            }
            FormatBar(
                active = ::active,
                sizes = if (selected.isEmpty()) setOf(sizeOf(typing)) else selected.map { sizeOf(it) }.toSet(),
                onToggle = { flag ->
                    val on = !active(flag)
                    apply { if (on) it or flag else it and flag.inv() }
                },
                onSize = { s -> apply { withSize(it, s) } },
                onAddTodo = ::toggleTask,
            )
        }
    }
}

@Composable
fun NoteInfo(note: Note, onClose: () -> Unit) {
    val lines = if (note.body.isEmpty()) emptyList() else note.body.split('\n')
    // Les marqueurs de tâche et les retours à la ligne ne sont pas comptés.
    val texts = lines.map { it.removePrefix(TODO).removePrefix(DONE) }
    val words = texts.sumOf { line -> line.split(Regex("\\s+")).count { it.isNotEmpty() } }
    val done = lines.count { it.startsWith(DONE) }
    val tasks = done + lines.count { it.startsWith(TODO) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Informations") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Créée le ${formatDate(note.createdAt)}")
                Text("Modifiée le ${formatDate(note.updatedAt)}")
                Text("Caractères : ${texts.sumOf { it.length }}")
                Text("Mots : $words")
                Text("Lignes : ${lines.size}")
                if (tasks > 0) Text("Tâches cochées : $done sur $tasks")
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fermer") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Trash(vm: NotesViewModel, onOpen: (Long) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var toDelete by remember { mutableStateOf<Long?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    val deleted = vm.notes.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Supprimés récemment") }, navigationIcon = {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
        }, actions = {
            if (deleted.isNotEmpty()) TextButton(onClick = { confirmAll = true }) { Text("Tout supprimer") }
        })
    }) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(if (deleted.isEmpty()) "Corbeille vide"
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

    if (confirmAll) ConfirmDelete(
        onCancel = { confirmAll = false },
        message = "Toutes les notes de la corbeille seront effacées définitivement.",
    ) { vm.emptyTrash(); confirmAll = false }

    toDelete?.let { id ->
        ConfirmDelete(onCancel = { toDelete = null }) { vm.deleteForever(id); toDelete = null }
    }
}

@Composable
fun ConfirmDelete(
    onCancel: () -> Unit,
    message: String = "Cette note ne pourra pas être récupérée.",
    onConfirm: () -> Unit,
) = AlertDialog(
    onDismissRequest = onCancel,
    title = { Text("Supprimer définitivement ?") },
    text = { Text(message) },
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
            Text(checklist(note.body, note.format, MaterialTheme.colorScheme.onSurfaceVariant),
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
    sizes: Set<Int>,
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
            TextButton(onClick = { menu = true }) {
                Text("Taille ${sizes.singleOrNull() ?: "mixte"}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                SIZES.forEach { value ->
                    val current = value in sizes
                    DropdownMenuItem(
                        text = { Text("$value", fontWeight = if (current) FontWeight.Bold else null) },
                        onClick = { onSize(value); menu = false },
                        modifier = if (current) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                                   else Modifier,
                        trailingIcon = if (current) {
                            { Icon(Icons.Default.Check, "Taille actuelle") }
                        } else null,
                    )
                }
            }
        }
    }
}
