package androidx.documentfile.provider

import android.content.Context
import android.net.Uri

class DocumentFile {
    val name: String? = null
    val uri: Uri = Uri.parse("")
    val isDirectory: Boolean = false
    val isFile: Boolean = false

    companion object {
        @JvmStatic
        fun fromTreeUri(context: Context, treeUri: Uri): DocumentFile? = null
    }

    fun findFile(displayName: String): DocumentFile? = null
    fun createDirectory(displayName: String): DocumentFile? = null
    fun createFile(mimeType: String, displayName: String): DocumentFile? = null
    fun delete(): Boolean = false
}
