package com.pes2013.imgtool

import android.app.Activity
import android.app.AlertDialog
import java.io.File

object InternalFileExplorer {

    fun show(
        activity: Activity,
        startAt: File,
        title: String,
        selectDirectories: Boolean,
        extensions: Set<String> = emptySet(),
        onSelected: (File) -> Unit
    ) {
        val root = android.os.Environment.getExternalStorageDirectory()
        val rootPath = root.canonicalPath

        fun isInsideRoot(file: File): Boolean {
            val path = file.canonicalPath
            return path == rootPath ||
                path.startsWith(rootPath + File.separator)
        }

        fun browse(folder: File) {
            val current = try {
                if (folder.isDirectory && folder.canRead() &&
                    isInsideRoot(folder)
                ) folder.canonicalFile else root.canonicalFile
            } catch (_: Exception) {
                root.canonicalFile
            }

            val children = try {
                current.listFiles()?.toList() ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }

            val directories = children
                .filter {
                    it.isDirectory && it.canRead() &&
                    !it.name.startsWith(".") &&
                    runCatching { isInsideRoot(it) }.getOrDefault(false)
                }
                .sortedBy { it.name.lowercase() }

            val files = children
                .filter {
                    it.isFile && it.canRead() &&
                    !it.name.startsWith(".") &&
                    runCatching { isInsideRoot(it) }.getOrDefault(false) &&
                    (extensions.isEmpty() ||
                        extensions.contains(it.extension.lowercase()))
                }
                .sortedBy { it.name.lowercase() }

            val targets = mutableListOf<File>()
            val labels = mutableListOf<String>()

            if (current.canonicalPath != rootPath) {
                labels.add("⬅ ..")
                targets.add(current.parentFile ?: root)
            }

            directories.forEach {
                labels.add("📁 ${it.name}/")
                targets.add(it)
            }

            files.forEach {
                labels.add("📄 ${it.name}")
                targets.add(it)
            }

            val builder = AlertDialog.Builder(activity)
                .setTitle("$title\n${current.absolutePath}")
                .setItems(labels.toTypedArray()) { _, which ->
                    val selected = targets[which]
                    if (selected.isDirectory) {
                        browse(selected)
                    } else if (!selectDirectories) {
                        onSelected(selected)
                    }
                }
                .setNegativeButton("BATAL", null)

            if (selectDirectories) {
                builder.setPositiveButton("PILIH FOLDER INI") { _, _ ->
                    onSelected(current)
                }
            }

            builder.show()
        }

        browse(startAt)
    }
}
