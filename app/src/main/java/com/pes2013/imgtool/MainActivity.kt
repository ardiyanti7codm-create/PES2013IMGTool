package com.pes2013.imgtool

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.widget.*
import android.text.TextWatcher
import android.text.Editable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.File
import java.io.BufferedOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

data class AfsEntry(val index: Long, val offset: Long, val size: Long)

class MainActivity : Activity() {
    private val pickImg = 100
    private val pickDir = 101
    private val pickEditedDds = 102

    private var imgUri: Uri? = null
    private var outUri: Uri? = null

    private lateinit var imgLabel: TextView
    private lateinit var dirLabel: TextView
    private lateinit var indexInput: EditText
    private lateinit var searchInput: EditText
    private lateinit var status: TextView
    private lateinit var extractButton: Button
    private lateinit var scanButton: Button
    private lateinit var entriesList: ListView

    private var allEntries = listOf<AfsEntry>()
    private var displayedEntries = listOf<AfsEntry>()
    private var scanCancelled = false
    private var ddsResults = mutableListOf<DdsResult>()
    private var displayedDdsResults = mutableListOf<DdsResult>()
    private lateinit var ddsSearchInput: EditText
    private var ddsList: ListView? = null
    private var ddsAdapter: ArrayAdapter<String>? = null
    private var ddsScanButton: Button? = null
    private var ddsCancelButton: Button? = null
    private var ddsProgress: ProgressBar? = null
    private var ddsScanning = false
    private var ddsExporting = false
    private var ddsImporting = false
    private var selectedDdsResult: DdsResult? = null
    private var editedDdsUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 24)
            setBackgroundColor(0xFF101010.toInt())
        }

        fun label(s: String, size: Float = 16f): TextView =
            TextView(this).apply {
                text = s
                textSize = size
                setTextColor(0xFFFFFFFF.toInt())
            }

        root.addView(label("PES 2013 IMG TOOL", 23f))
        root.addView(label("AFS / IMG BIN Extractor v2.0", 14f))
        root.addView(space(20))

        root.addView(label("1. FILE IMG / AFS"))
        imgLabel = label("Belum memilih file IMG")
        root.addView(imgLabel)

        root.addView(Button(this).apply {
            text = "PILIH FILE IMG"
            setOnClickListener { chooseImg() }
        })

        root.addView(space(16))
        root.addView(label("2. FOLDER HASIL"))

        dirLabel = label("Belum memilih folder output")
        root.addView(dirLabel)

        root.addView(Button(this).apply {
            text = "PILIH FOLDER"
            setOnClickListener { chooseDir() }
        })

        root.addView(space(16))
        root.addView(label("3. INDEKS BIN"))

        indexInput = EditText(this).apply {
            inputType = 2
            setText("1846")
            setTextColor(0xFFFFFFFF.toInt())
            setHint("Masukkan indeks")
        }
        root.addView(indexInput)

        extractButton = Button(this).apply {
            text = "EXTRACT BIN"
            isEnabled = false
            setOnClickListener { extractOne() }
        }
        root.addView(extractButton)

        root.addView(space(20))
        root.addView(label("4. DAFTAR ISI IMG", 19f))

        scanButton = Button(this).apply {
            text = "BACA DAFTAR IMG"
            isEnabled = false
            setOnClickListener { scanImg() }
        }
        root.addView(scanButton)

        searchInput = EditText(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFAAAAAA.toInt())
            hint = "Cari nomor indeks..."
            setSingleLine(true)
        }
        root.addView(searchInput)

        entriesList = ListView(this).apply {
            setBackgroundColor(0xFF202020.toInt())
            setOnItemClickListener { _, _, position, _ ->
                val entry = displayedEntries[position]
                indexInput.setText(entry.index.toString())
                status.text = "Dipilih: unnamed_${entry.index}.bin"
            }
        }

        val listHeight = (300 * resources.displayMetrics.density).toInt()
        root.addView(
            entriesList,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                listHeight
            )
        )

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterEntries(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        root.addView(space(24))
        root.addView(label("5. PEMINDAI TEKSTUR DDS", 19f))
        root.addView(label(
            "Cari tekstur DDS di seluruh indeks BIN, termasuk data zlib.",
            12f
        ))

        ddsScanButton = Button(this).apply {
            text = "SCAN SEMUA DDS"
            isEnabled = false
            setOnClickListener { startDdsScan() }
        }
        root.addView(ddsScanButton)

        ddsCancelButton = Button(this).apply {
            text = "BATALKAN PEMINDAIAN"
            isEnabled = false
            setOnClickListener { cancelDdsScan() }
        }
        root.addView(ddsCancelButton)

        ddsProgress = ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
        }
        root.addView(ddsProgress)

        ddsSearchInput = EditText(this).apply {
            hint = "Cari BIN / resolusi / format DDS..."
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFAAAAAA.toInt())
        }
        root.addView(ddsSearchInput)

        root.addView(Button(this).apply {
            text = "PILIH DDS MODIFIKASI"
            setOnClickListener { chooseEditedDds() }
        })

        root.addView(Button(this).apply {
            text = "EXPORT DDS TERPILIH"
            setOnClickListener { exportSelectedDds() }
        })

        root.addView(Button(this).apply {
            text = "PREVIEW DDS TERPILIH"
            setOnClickListener { previewSelectedDds() }
        })

        root.addView(Button(this).apply {
            text = "IMPORT DDS + BUILD IMG"
            setOnClickListener { importEditedDds() }
        })

        ddsSearchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                filterDdsResults(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        ddsList = ListView(this).apply {
            setBackgroundColor(0xFF202020.toInt())
            setOnItemClickListener { _, _, position, _ ->
                selectedDdsResult = displayedDdsResults.getOrNull(position)
                selectedDdsResult?.let {
                    status.text = "DDS dipilih: BIN ${it.index} | " +
                        "${it.width}x${it.height} | ${it.format} | " +
                        if (it.compressed) "ZLIB" else "RAW"
                }
            }
        }

        val ddsListHeight = (240 * resources.displayMetrics.density).toInt()
        root.addView(
            ddsList,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ddsListHeight
            )
        )

        ddsAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            mutableListOf<String>()
        )
        ddsList?.adapter = ddsAdapter

        status = label("Siap. IMG tidak akan diubah.", 14f)
        root.addView(space(16))
        root.addView(status)

        root.addView(space(12))
        root.addView(label(
            "Daftar isi membaca indeks AFS. Ketuk salah satu entri untuk memilih BIN.",
            12f
        ))

        setContentView(ScrollView(this).apply {
            addView(root)
        })
    }

    private fun space(h: Int) =
        android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, h)
        }

    private fun chooseImg() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, pickImg)
    }

    private fun chooseDir() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(i, pickDir)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data?.data == null) return

        val uri = data.data!!

        if (requestCode == pickImg) {
            val requiredFlags =
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val grantedFlags = data!!.flags and requiredFlags

            if (grantedFlags != requiredFlags) {
                imgUri = null
                imgLabel.text = "IMG belum dipilih"
                status.text = "Penyedia file tidak memberikan izin baca dan tulis."
            } else {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri, grantedFlags
                    )
                    imgUri = uri
                    imgLabel.text = uri.lastPathSegment ?: uri.toString()
                } catch (e: Exception) {
                    imgUri = null
                    status.text = "Izin IMG gagal disimpan: ${e.message}"
                }
            }
        } else if (requestCode == pickDir) {
            outUri = uri
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            dirLabel.text = uri.lastPathSegment ?: uri.toString()
        } else if (requestCode == pickEditedDds) {
            editedDdsUri = uri
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            status.text = "DDS modifikasi dipilih."
        }

        extractButton.isEnabled = imgUri != null && outUri != null
        scanButton.isEnabled = imgUri != null
        ddsScanButton?.isEnabled = imgUri != null
    }

    private fun scanImg() {
        val source = imgUri ?: return

        scanButton.isEnabled = false
        status.text = "Membaca daftar isi IMG..."

        Thread {
            try {
                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")

                val input = FileInputStream(pfd.fileDescriptor)
                val channel = input.channel

                val entries = try {
                    channel.position(0)

                    val magic = ByteArray(4)
                    readFully(channel, ByteBuffer.wrap(magic))

                    if (!magic.contentEquals(
                        byteArrayOf(0x41, 0x46, 0x53, 0x00)
                    )) {
                        throw Exception("Header bukan AFS")
                    }

                    channel.position(4)
                    val count = readU32(channel)

                    if (count <= 0 || count > 1000000) {
                        throw Exception("Jumlah entri AFS tidak valid")
                    }

                    val result = ArrayList<AfsEntry>()

                    for (i in 0 until count) {
                        channel.position(8L + i * 8L)
                        val offset = readU32(channel)
                        val size = readU32(channel)

                        result.add(AfsEntry(i, offset, size))
                    }

                    result
                } finally {
                    channel.close()
                    pfd.close()
                }

                runOnUiThread {
                    allEntries = entries
                    filterEntries(searchInput.text.toString())
                    status.text = "Selesai membaca ${entries.size} entri AFS."
                    scanButton.isEnabled = true
                }

            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Gagal membaca IMG: ${e.message}"
                    scanButton.isEnabled = true
                }
            }
        }.start()
    }

    private fun startDdsScan() {
        val source = imgUri ?: return
        if (ddsScanning || ddsExporting) return

        scanCancelled = false
        ddsScanning = true
        ddsResults.clear()
        displayedDdsResults.clear()
        ddsAdapter?.clear()
        ddsProgress?.progress = 0
        ddsScanButton?.isEnabled = false
        ddsCancelButton?.isEnabled = true
        status.text = "Memulai pemindaian DDS..."

        Thread {
            var found = 0
            var completed = false

            try {
                val tempDir = File(cacheDir, "pes_dds_temp")
                if (tempDir.exists()) {
                    tempDir.listFiles()?.forEach { it.delete() }
                } else {
                    tempDir.mkdirs()
                }

                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")

                try {
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        channel.position(0)
                        val magic = ByteArray(4)
                        readFully(channel, ByteBuffer.wrap(magic))

                        if (!magic.contentEquals(
                            byteArrayOf(0x41, 0x46, 0x53, 0x00)
                        )) throw Exception("Header bukan AFS")

                        channel.position(4)
                        val count = readU32(channel)
                        if (count <= 0 || count > 1000000) {
                            throw Exception("Jumlah entri AFS tidak valid")
                        }

                        for (i in 0 until count) {
                            if (scanCancelled) break

                            val percent = ((i + 1) * 100L / count).toInt()
                            runOnUiThread {
                                ddsProgress?.progress = percent
                                status.text = "Memindai BIN ${i + 1} dari $count ($percent%)"
                            }

                            channel.position(8L + i * 8L)
                            val offset = readU32(channel)
                            val size = readU32(channel)

                            if (size <= 0 || offset > channel.size() ||
                                size > channel.size() - offset) continue

                            DdsScanner.scanEntry(
                                source = channel,
                                index = i,
                                start = offset,
                                length = size,
                                tempDir = tempDir,
                                onFound = { result ->
                                    synchronized(ddsResults) {
                                        ddsResults.add(result)
                                        found++
                                    }
                                    runOnUiThread {
                                        filterDdsResults(
                                            ddsSearchInput.text.toString()
                                        )
                                    }
                                },
                                shouldCancel = { scanCancelled }
                            )
                        }
                        completed = !scanCancelled
                    }
                } finally {
                    pfd.close()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Gagal scan DDS: ${e.message}"
                }
            } finally {
                runOnUiThread {
                    ddsScanning = false
                    ddsScanButton?.isEnabled = imgUri != null
                    ddsCancelButton?.isEnabled = false
                    status.text = if (completed) {
                        "Pemindaian selesai. Ditemukan $found DDS."
                    } else if (scanCancelled) {
                        "Pemindaian dibatalkan. Ditemukan $found DDS."
                    } else {
                        status.text
                    }
                }
            }
        }.start()
    }

    private fun exportDds(position: Int) {
        if (ddsScanning || ddsExporting) return

        val source = imgUri ?: return
        val target = outUri ?: run {
            status.text = "Pilih folder output terlebih dahulu."
            return
        }

        val result = displayedDdsResults.getOrNull(position) ?: return

        ddsExporting = true
        status.text = "Mengekspor DDS..."

        Thread {
            var tempOutput: File? = null

            try {
                val tempFile = File.createTempFile("pes_export_", ".dds", cacheDir)
                tempOutput = tempFile

                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")

                try {
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        DdsScanner.extract(channel, result, tempFile)
                    }
                } finally {
                    pfd.close()
                }

                val name = "unnamed_${result.index}_${result.width}x${result.height}.dds"
                val dir = android.provider.DocumentsContract
                    .buildDocumentUriUsingTree(
                        target,
                        android.provider.DocumentsContract.getTreeDocumentId(target)
                    )

                val doc = android.provider.DocumentsContract.createDocument(
                    contentResolver,
                    dir,
                    "application/octet-stream",
                    name
                ) ?: throw Exception("Gagal membuat file DDS")

                contentResolver.openOutputStream(doc, "w")!!.use { output ->
                    FileInputStream(tempFile).use { input ->
                        input.copyTo(output, 64 * 1024)
                    }
                }

                runOnUiThread {
                    status.text = "Berhasil mengekspor:\n$name\n${tempFile.length()} byte"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Gagal ekspor DDS: ${e.message}"
                }
            } finally {
                tempOutput?.delete()
                runOnUiThread { ddsExporting = false }
            }
        }.start()
    }

    private fun chooseEditedDds() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickEditedDds)
    }

    private fun exportSelectedDds() {
        val result = selectedDdsResult ?: run {
            status.text = "Pilih DDS dari daftar scan terlebih dahulu."
            return
        }
        val position = displayedDdsResults.indexOf(result)
        if (position < 0) {
            status.text = "DDS terpilih tidak ditemukan di daftar."
            return
        }
        exportDds(position)
    }

    private fun importEditedDds() {
        if (ddsScanning || ddsExporting || ddsImporting) return

        val result = selectedDdsResult ?: run {
            status.text = "Pilih DDS dari daftar scan terlebih dahulu."
            return
        }
        val source = imgUri ?: run {
            status.text = "Pilih IMG asli dengan izin baca dan tulis."
            return
        }
        val editedUri = editedDdsUri ?: run {
            status.text = "Pilih DDS modifikasi terlebih dahulu."
            return
        }

        ddsImporting = true
        status.text = "Membangun IMG sementara..."

        Thread {
            var editedTemp: File? = null
            var binTemp: File? = null
            var imgTemp: File? = null

            try {
                val editedFile = File.createTempFile(
                    "pes_edited_", ".dds", cacheDir
                )
                val binFile = File.createTempFile(
                    "pes_rebuilt_", ".bin", cacheDir
                )
                val imgFile = File.createTempFile(
                    "pes_rebuilt_", ".img", cacheDir
                )
                editedTemp = editedFile
                binTemp = binFile
                imgTemp = imgFile

                contentResolver.openInputStream(editedUri)?.use { input ->
                    editedFile.outputStream().use { output ->
                        input.copyTo(output, 65536)
                    }
                } ?: throw Exception("Tidak bisa membaca DDS modifikasi")

                // Tahap 1: buat BIN pengganti.
                val pfdRead = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membaca IMG asli")

                try {
                    FileInputStream(pfdRead.fileDescriptor).channel.use { channel ->
                        channel.position(0)

                        val magic = ByteArray(4)
                        readFully(channel, ByteBuffer.wrap(magic))
                        if (!magic.contentEquals(
                            byteArrayOf(0x41, 0x46, 0x53, 0x00)
                        )) throw Exception("Header bukan AFS")

                        channel.position(4)
                        val count = readU32(channel)

                        if (result.index < 0 || result.index >= count) {
                            throw Exception("Indeks BIN tidak valid")
                        }

                        channel.position(8L + result.index * 8L)
                        val binStart = readU32(channel)
                        val binSize = readU32(channel)

                        if (binStart > channel.size() ||
                            binSize > channel.size() - binStart) {
                            throw Exception("Offset atau ukuran BIN tidak valid")
                        }

                        DdsReplacer.replace(
                            channel, binStart, binSize,
                            result, editedFile, binFile
                        )
                    }
                } finally {
                    pfdRead.close()
                }

                // Tahap 2: bangun IMG lengkap di cache.
                val pfdBuild = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membaca ulang IMG asli")

                try {
                    FileInputStream(pfdBuild.fileDescriptor).channel.use { channel ->
                        FileOutputStream(imgFile).use { output ->
                            AfsRebuilder.build(
                                channel, result.index, binFile, output
                            )
                        }
                    }
                } finally {
                    pfdBuild.close()
                }

                // Tahap 3: validasi hasil sebelum menyentuh IMG asli.
                if (!imgFile.isFile || imgFile.length() < 8) {
                    throw Exception("IMG hasil rebuild kosong atau tidak lengkap")
                }

                FileInputStream(imgFile).use { input ->
                    val magic = ByteArray(4)
                    var position = 0
                    while (position < magic.size) {
                        val n = input.read(magic, position, magic.size - position)
                        if (n < 0) throw Exception("Header IMG hasil terpotong")
                        position += n
                    }
                    if (!magic.contentEquals(
                        byteArrayOf(0x41, 0x46, 0x53, 0x00)
                    )) throw Exception("Validasi header IMG hasil gagal")
                }

                // Tahap 4: baru sekarang timpa IMG asli.
                val output = contentResolver.openOutputStream(source, "rwt")
                    ?: throw Exception("Penyedia file tidak mendukung penulisan IMG")

                output.use { destination ->
                    imgFile.inputStream().use { input ->
                        input.copyTo(destination, 1024 * 1024)
                    }
                    destination.flush()
                }

                val rebuiltImgSize = imgFile.length()

                runOnUiThread {
                    status.text =
                        "BERHASIL!\nIMG asli sudah ditimpa.\n" +
                        "BIN ${result.index} sudah diganti.\n" +
                        "Ukuran IMG: $rebuiltImgSize byte"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "GAGAL IMPORT DDS: ${e.message}"
                }
            } finally {
                editedTemp?.delete()
                binTemp?.delete()
                imgTemp?.delete()
                runOnUiThread { ddsImporting = false }
            }
        }.start()
    }

    private fun cancelDdsScan() {
        if (!ddsScanning) return
        scanCancelled = true
        ddsCancelButton?.isEnabled = false
        status.text = "Meminta pembatalan pemindaian..."
    }

    private fun filterEntries(query: String) {
        val q = query.trim()

        displayedEntries = if (q.isEmpty()) {
            allEntries
        } else {
            allEntries.filter {
                it.index.toString().contains(q)
            }
        }

        val rows = displayedEntries.map {
            "unnamed_${it.index}.bin\nOffset: ${it.offset} | Ukuran: ${it.size} byte"
        }

        entriesList.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            rows
        )
    }


    private fun previewSelectedDds() {
        if (ddsScanning || ddsExporting || ddsImporting) {
            status.text = "Tunggu proses sebelumnya selesai."
            return
        }

        val result = selectedDdsResult ?: run {
            status.text = "Pilih DDS dari daftar terlebih dahulu."
            return
        }

        val source = imgUri ?: return
        status.text = "Menyiapkan preview DDS..."

        Thread {
            var previewFile: File? = null

            try {
                previewFile = File(cacheDir, "dds_preview_${result.index}_${result.offset}.dds")

                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")

                try {
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        DdsScanner.extract(channel, result, previewFile!!)
                    }
                } finally {
                    pfd.close()
                }

                val bitmap = DdsPreviewDecoder.decode(previewFile!!)

                runOnUiThread {
                    val image = ZoomImageView(this).apply {
                        setImageBitmap(bitmap)
                    }

                    val info = TextView(this).apply {
                        setTextColor(0xFFFFFFFF.toInt())
                        textSize = 14f
                        setPadding(12, 12, 12, 12)
                        text = "BIN ${result.index}\n" +
                            "Resolusi: ${result.width} × ${result.height}\n" +
                            "Format: ${result.format}\n" +
                            "Mipmap: ${result.mipmaps}\n" +
                            "Ukuran: ${result.size} byte\n" +
                            "Sumber: ${if (result.compressed) "ZLIB" else "RAW"}\n\n" +
                            "Cubit untuk zoom, geser untuk melihat tekstur."
                    }

                    val layout = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundColor(0xFF181818.toInt())
                        addView(info)
                        addView(
                            image,
                            LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                (360 * resources.displayMetrics.density).toInt()
                            )
                        )
                    }

                    android.app.AlertDialog.Builder(this)
                        .setTitle("Preview DDS")
                        .setView(layout)
                        .setPositiveButton("TUTUP", null)
                        .show()

                    status.text = "Preview DDS berhasil dibuka."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Preview gagal: ${e.message}"
                }
            } finally {
                // File preview tidak langsung dihapus agar proses decoder selesai.
            }
        }.start()
    }

    private fun filterDdsResults(query: String) {
        val q = query.trim().lowercase()

        val results = synchronized(ddsResults) {
            if (q.isEmpty()) {
                ddsResults.toList()
            } else {
                ddsResults.filter {
                    "unnamed_${it.index}.bin".contains(q) ||
                    "unnamed_${it.index}".contains(q) ||
                    it.index.toString().contains(q) ||
                    "${it.width}x${it.height}".contains(q) ||
                    it.format.lowercase().contains(q) ||
                    (if (it.compressed) "zlib" else "raw").contains(q)
                }
            }
        }

        displayedDdsResults.clear()
        displayedDdsResults.addAll(results)

        ddsAdapter?.clear()
        ddsAdapter?.addAll(results.map {
            "BIN ${it.index} | ${it.width}x${it.height} | ${it.format} | " +
                if (it.compressed) "zlib" else "raw"
        })
        ddsAdapter?.notifyDataSetChanged()
    }

    private fun extractOne() {
        val source = imgUri ?: return
        val target = outUri ?: return

        val idx = indexInput.text.toString().toLongOrNull()

        if (idx == null || idx < 0 || idx > 1000000) {
            status.text = "Indeks tidak valid"
            return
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

                    if (!magic.contentEquals(
                        byteArrayOf(0x41, 0x46, 0x53, 0x00)
                    )) {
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

                    val dir = android.provider.DocumentsContract
                        .buildDocumentUriUsingTree(
                            target,
                            android.provider.DocumentsContract.getTreeDocumentId(target)
                        )

                    val doc = android.provider.DocumentsContract.createDocument(
                        contentResolver,
                        dir,
                        "application/octet-stream",
                        name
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
                        status.text =
                            "Berhasil: $name\nUkuran: $size byte\nJumlah entri AFS: $count"
                    }

                } finally {
                    channel.close()
                    pfd.close()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Gagal: ${e.message}"
                }
            } finally {
                runOnUiThread {
                    extractButton.isEnabled = true
                }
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
