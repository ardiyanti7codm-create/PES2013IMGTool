package com.pes2013.imgtool

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.widget.*
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.io.BufferedOutputStream

class MainActivity : Activity() {
    private val pickImg = 100
    private val pickDir = 101
    private var imgUri: Uri? = null
    private var outUri: Uri? = null
    private lateinit var imgLabel: TextView
    private lateinit var dirLabel: TextView
    private lateinit var indexInput: EditText
    private lateinit var status: TextView
    private lateinit var extractButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 24)
            setBackgroundColor(0xFF101010.toInt())
        }
        fun label(s: String, size: Float = 16f): TextView =
            TextView(this).apply { text = s; textSize = size; setTextColor(0xFFFFFFFF.toInt()) }
        root.addView(label("PES 2013 IMG TOOL", 23f))
        root.addView(label("AFS / IMG BIN Extractor", 14f).apply { setTextColor(0xFFBBBBBB.toInt()) })
        root.addView(space(22))
        root.addView(label("1. FILE IMG / AFS"))
        imgLabel = label("Belum memilih dt0c.img")
        root.addView(imgLabel)
        root.addView(Button(this).apply {
            text = "PILIH FILE IMG"
            setOnClickListener { chooseImg() }
        })
        root.addView(space(18))
        root.addView(label("2. FOLDER HASIL"))
        dirLabel = label("Belum memilih folder output")
        root.addView(dirLabel)
        root.addView(Button(this).apply {
            text = "PILIH FOLDER"
            setOnClickListener { chooseDir() }
        })
        root.addView(space(18))
        root.addView(label("3. INDEKS BIN (contoh: 1846)"))
        indexInput = EditText(this).apply {
            inputType = 2
            setText("1846")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFAAAAAA.toInt())
            setHint("Masukkan indeks")
        }
        root.addView(indexInput)
        extractButton = Button(this).apply {
            text = "EXTRACT BIN"
            isEnabled = false
            setOnClickListener { extractOne() }
        }
        root.addView(space(14))
        root.addView(extractButton)
        status = label("Siap. IMG tidak akan diubah.", 14f)
        root.addView(space(14))
        root.addView(status)
        root.addView(space(12))
        root.addView(label("Catatan: ekstraksi membaca indeks AFS (offset + size), tidak menyalin seluruh IMG.", 12f).apply {
            setTextColor(0xFFBBBBBB.toInt())
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun space(h: Int) = Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, h) }

    private fun chooseImg() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        }
        startActivityForResult(i, pickImg)
    }

    private fun chooseDir() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(i, pickDir)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data!!
        if (requestCode == pickImg) {
            imgUri = uri
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            imgLabel.text = uri.lastPathSegment ?: uri.toString()
        } else if (requestCode == pickDir) {
            outUri = uri
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            dirLabel.text = uri.lastPathSegment ?: uri.toString()
        }
        extractButton.isEnabled = imgUri != null && outUri != null
    }

    private fun extractOne() {
        val source = imgUri ?: return
        val target = outUri ?: return
        val idx = indexInput.text.toString().toLongOrNull()
        if (idx == null || idx < 0 || idx > 1000000) {
            status.text = "Indeks tidak valid"; return
        }

        extractButton.isEnabled = false
        status.text = "Mengekstrak..."

        Thread {
            try {
                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")
                val input = FileInputStream(pfd.fileDescriptor)
                val channel = input.channel

                try {
                    channel.position(0)
                    val magic = ByteArray(4)
                    readFully(channel, ByteBuffer.wrap(magic))

                    if (!magic.contentEquals(byteArrayOf(0x41, 0x46, 0x53, 0x00))) {
                        throw Exception("Header bukan AFS")
                    }

                    channel.position(4)
                    val count = readU32(channel)

                    if (idx >= count) {
                        throw Exception("Indeks di luar batas. Jumlah entri: $count")
                    }

                    channel.position(8L + idx * 8L)
                    val offset = readU32(channel)
                    val size = readU32(channel)
                    val fileLength = channel.size()

                    if (offset > fileLength || size > fileLength - offset) {
                        throw Exception("Offset/ukuran tidak valid")
                    }

                    val name = "unnamed_${idx}.bin"
                    val dir = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        target,
                        android.provider.DocumentsContract.getTreeDocumentId(target)
                    )
                    val doc = android.provider.DocumentsContract.createDocument(
                        contentResolver, dir, "application/octet-stream", name
                    ) ?: throw Exception("Gagal membuat file output")

                    channel.position(offset)

                    contentResolver.openOutputStream(doc, "w")!!.use { os ->
                        BufferedOutputStream(os).use { out ->
                            val buf = ByteArray(1024 * 1024)
                            var remaining = size

                            while (remaining > 0) {
                                val n = minOf(buf.size.toLong(), remaining).toInt()
                                val buffer = ByteBuffer.wrap(buf, 0, n)
                                readFully(channel, buffer)
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                    }

                    runOnUiThread {
                        status.text = "Berhasil: $name\nUkuran: $size byte\nJumlah entri AFS: $count"
                    }
                } finally {
                    channel.close()
                    pfd.close()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Gagal: ${e.message}" }
            } finally {
                runOnUiThread { extractButton.isEnabled = true }
            }
        }.start()
    }

    private fun readFully(channel: FileChannel, buffer: ByteBuffer) {
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer)
            if (n < 0) throw java.io.EOFException("File IMG terpotong")
        }
    }

    private fun readU32(channel: FileChannel): Long {
        val b = ByteBuffer.allocate(4)
        readFully(channel, b)
        b.flip()
        return (b.get().toLong() and 255) or
            ((b.get().toLong() and 255) shl 8) or
            ((b.get().toLong() and 255) shl 16) or
            ((b.get().toLong() and 255) shl 24)
    }
}
