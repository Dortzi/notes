package fr.notes.app

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

const val BACKUP_NAME = "notes-sauvegarde.json"

/** Cherche le fichier de sauvegarde dans le dossier choisi. */
fun findBackup(resolver: ContentResolver, folder: Uri): Uri? {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(
        folder, DocumentsContract.getTreeDocumentId(folder),
    )
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
    val cursor = resolver.query(children, columns, null, null, null)
        ?: throw IOException("Dossier illisible")
    cursor.use {
        while (it.moveToNext()) {
            if (it.getString(1) == BACKUP_NAME) {
                return DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0))
            }
        }
    }
    return null
}

fun writeBackup(resolver: ContentResolver, folder: Uri, content: String) {
    val parent = DocumentsContract.buildDocumentUriUsingTree(
        folder, DocumentsContract.getTreeDocumentId(folder),
    )
    val target = findBackup(resolver, folder)
        ?: DocumentsContract.createDocument(resolver, parent, "application/json", BACKUP_NAME)
        ?: throw IOException("Création impossible")
    val out = resolver.openOutputStream(target, "wt") ?: throw IOException("Écriture impossible")
    out.use { it.write(content.toByteArray()) }
}

fun readText(resolver: ContentResolver, uri: Uri): String {
    val input = resolver.openInputStream(uri) ?: throw IOException("Lecture impossible")
    return input.use { it.readBytes().decodeToString() }
}

/** Réunit deux listes ; pour une même note, la version modifiée le plus récemment l'emporte. */
fun merge(local: List<Note>, saved: List<Note>): List<Note> =
    (local + saved).groupBy { it.id }.values.map { versions -> versions.maxBy { it.updatedAt } }
