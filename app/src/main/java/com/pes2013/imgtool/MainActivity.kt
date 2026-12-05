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
    private val pickEditedDdsDir = 103
    private val pickBinFiles = 104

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
    private val selectedBinIndices = mutableSetOf<Long>()
    private val selectedDdsKeys = mutableSetOf<Pair<Long, Long>>()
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
    private var editedDdsDirUri: Uri? = null
    private var selectedBinUris: List<Uri> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val d = resources.displayMetrics.density
            setPadding(
                (20 * d).toInt(),
                (24 * d).toInt(),
                (20 * d).toInt(),
                (24 * d).toInt()
            )
            setBackgroundColor(0xFF0B1118.toInt())
        }

        fun label(s: String, size: Float = 16f): TextView =
            TextView(this).apply {
                text = s
                textSize = size
                setTextColor(0xFFFFFFFF.toInt())
            }

        fun createPanel(): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val d = resources.displayMetrics.density
                setPadding(
                    (16 * d).toInt(),
                    (16 * d).toInt(),
                    (16 * d).toInt(),
                    (16 * d).toInt()
                )
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFF14212C.toInt())
                    cornerRadius = 14 * d
                    setStroke((1 * d).toInt(), 0xFF293C49.toInt())
                }
            }


        fun styleTree(view: android.view.View) {
            val density = resources.displayMetrics.density
            fun dp(v: Int) = (v * density).toInt()

            when (view) {
                is Button -> {
                    val danger = view.text.toString().contains("BATALKAN")
                    val color = if (danger) 0xFFB94752.toInt() else 0xFF087F8C.toInt()
                    view.background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(color)
                        cornerRadius = dp(12).toFloat()
                    }
                    view.setTextColor(0xFFFFFFFF.toInt())
                    view.textSize = 13f
                    view.isAllCaps = false
                    view.setPadding(dp(16), dp(12), dp(16), dp(12))
                }

                is EditText -> {
                    view.background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(0xFF1B2936.toInt())
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(1), 0xFF34505F.toInt())
                    }
                    view.setTextColor(0xFFEAF5FA.toInt())
                    view.setHintTextColor(0xFF8CA3B2.toInt())
                    view.setPadding(dp(12), dp(10), dp(12), dp(10))
                }

                is ListView -> {
                    view.setBackgroundColor(0xFF14212C.toInt())
                    view.divider = android.graphics.drawable.ColorDrawable(0xFF293C49.toInt())
                    view.dividerHeight = dp(1)
                }

                is TextView -> {
                    view.setTextColor(0xFFEAF2F8.toInt())
                }
            }

            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    styleTree(view.getChildAt(i))
                }
            }
        }
        val headerTitle = label("PES 2013 IMG TOOL", 23f)
        val headerSubtitle = label("AFS / IMG BIN Extractor v2.0", 14f)

        val headerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val d = resources.displayMetrics.density
            setPadding(
                (18 * d).toInt(),
                (18 * d).toInt(),
                (18 * d).toInt(),
                (18 * d).toInt()
            )
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF142432.toInt())
                cornerRadius = 16 * d
                setStroke((1 * d).toInt(), 0xFF00CFE8.toInt())
            }
            addView(headerTitle)
            addView(headerSubtitle)
        }

        root.addView(headerPanel)
        root.addView(space(20))

        val imgPanel = createPanel()

        imgPanel.addView(label("1. FILE IMG / AFS"))
        imgLabel = label("Belum memilih file IMG")
        imgPanel.addView(imgLabel)

        imgPanel.addView(Button(this).apply {
            text = "PILIH FILE IMG"
            setOnClickListener { chooseImg() }
        })

        imgPanel.addView(space(16))
        imgPanel.addView(label("2. FOLDER HASIL"))

        dirLabel = label("Belum memilih folder output")
        imgPanel.addView(dirLabel)

        imgPanel.addView(Button(this).apply {
            text = "PILIH FOLDER"
            setOnClickListener { chooseDir() }
        })

        root.addView(imgPanel)
        root.addView(space(16))
        val binPanel = createPanel()

        binPanel.addView(label("3. INDEKS BIN"))

        indexInput = EditText(this).apply {
            inputType = 2
            setText("1846")
            setTextColor(0xFFFFFFFF.toInt())
            setHint("Masukkan indeks")
        }
        binPanel.addView(indexInput)

        extractButton = Button(this).apply {
            text = "EXTRACT BIN"
            isEnabled = false
            setOnClickListener { extractOne() }
        }
        binPanel.addView(extractButton)

        root.addView(binPanel)
        root.addView(space(20))
        val indexPanel = createPanel()
        indexPanel.addView(label("4. DAFTAR ISI IMG", 19f))

        scanButton = Button(this).apply {
            text = "BACA DAFTAR IMG"
            isEnabled = false
            setOnClickListener { scanImg() }
        }
        indexPanel.addView(scanButton)

        searchInput = EditText(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFAAAAAA.toInt())
            hint = "Cari nomor indeks..."
            setSingleLine(true)
        }
        indexPanel.addView(searchInput)

        entriesList = ListView(this).apply {
            setBackgroundColor(0xFF202020.toInt())
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)

                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL ->
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
            setOnItemClickListener { _, _, position, _ ->
                val entry = displayedEntries[position]
                if (isItemChecked(position)) {
                    selectedBinIndices.add(entry.index)
                } else {
                    selectedBinIndices.remove(entry.index)
                }
                indexInput.setText(entry.index.toString())
                status.text = "BIN dicentang: ${selectedBinIndices.size}"
            }
        }

        val listHeight = (300 * resources.displayMetrics.density).toInt()
        indexPanel.addView(
            entriesList,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                listHeight
            )
        )

        root.addView(indexPanel)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterEntries(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        root.addView(space(24))
        val ddsPanel = createPanel()
        ddsPanel.addView(label("5. PEMINDAI TEKSTUR DDS", 19f))
        ddsPanel.addView(label(
            "Cari tekstur DDS di seluruh indeks BIN, termasuk data zlib.",
            12f
        ))

        ddsScanButton = Button(this).apply {
            text = "SCAN SEMUA DDS"
            isEnabled = false
            setOnClickListener { startDdsScan() }
        }
        ddsPanel.addView(ddsScanButton)

        ddsCancelButton = Button(this).apply {
            text = "BATALKAN PEMINDAIAN"
            isEnabled = false
            setOnClickListener { cancelDdsScan() }
        }
        ddsPanel.addView(ddsCancelButton)

        ddsProgress = ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
        }
        ddsPanel.addView(ddsProgress)

        ddsSearchInput = EditText(this).apply {
            hint = "Cari BIN / resolusi / format DDS..."
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFAAAAAA.toInt())
        }
        ddsPanel.addView(ddsSearchInput)

        ddsPanel.addView(Button(this).apply {
            text = "PILIH FOLDER DDS MODIFIKASI"
            setOnClickListener { chooseEditedDdsFolder() }
        })

        ddsPanel.addView(Button(this).apply {
            text = "EXPORT DDS TERPILIH"
            setOnClickListener { exportSelectedDds() }
        })

        ddsPanel.addView(Button(this).apply {
            text = "PREVIEW DDS TERPILIH"
            setOnClickListener { previewSelectedDds() }
        })

        ddsPanel.addView(Button(this).apply {
            text = "IMPORT DDS + BUILD IMG"
            setOnClickListener { importEditedDdsBatch() }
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
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)

                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL ->
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
            setOnItemClickListener { _, _, position, _ ->
                selectedDdsResult = displayedDdsResults.getOrNull(position)
                selectedDdsResult?.let {
                    val key = Pair(it.index, it.offset)
                    if (isItemChecked(position)) {
                        selectedDdsKeys.add(key)
                    } else {
                        selectedDdsKeys.remove(key)
                    }
                    status.text = "DDS dicentang: ${selectedDdsKeys.size}. " +
                        "Terakhir dipilih: BIN ${it.index}"
                }
            }
        }

        val ddsListHeight = (240 * resources.displayMetrics.density).toInt()
        ddsPanel.addView(
            ddsList,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ddsListHeight
            )
        )

        root.addView(ddsPanel)
        root.addView(space(16))

        ddsAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            mutableListOf<String>()
        )
        ddsList?.adapter = ddsAdapter

        val binImportPanel = createPanel()
        binImportPanel.addView(label("6. IMPORT BIN MODIFIKASI", 19f))
        binImportPanel.addView(label(
            "Nama file harus berupa indeks BIN, contoh 1846.bin.",
            12f
        ))
        binImportPanel.addView(Button(this).apply {
            text = "PILIH BIN MODIFIKASI"
            setOnClickListener { chooseBinFiles() }
        })
        binImportPanel.addView(Button(this).apply {
            text = "IMPORT BIN + BUILD IMG"
            setOnClickListener { importSelectedBinFiles() }
        })
        root.addView(binImportPanel)
        root.addView(space(16))

        status = label("Siap. IMG tidak akan diubah.", 14f)
        root.addView(space(16))
        root.addView(status)

        root.addView(space(12))
        root.addView(label(
            "Daftar isi membaca indeks AFS. Ketuk salah satu entri untuk memilih BIN.",
            12f
        ))

        styleTree(root)

        headerTitle.setTextColor(0xFF00D9F5.toInt())
        headerTitle.setTypeface(null, android.graphics.Typeface.BOLD)
        headerSubtitle.setTextColor(0xFF9DB8C8.toInt())

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0B1118.toInt())
            isFillViewport = true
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

    private fun chooseBinFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, pickBinFiles)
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

        if (resultCode != RESULT_OK) return

        if (requestCode == pickBinFiles) {
            val picked = mutableListOf<Uri>()
            val clip = data?.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) {
                    picked.add(clip.getItemAt(i).uri)
                }
            } else {
                data?.data?.let { picked.add(it) }
            }
            selectedBinUris = picked.distinct()
            status.text = if (selectedBinUris.isEmpty()) {
                "Tidak ada BIN dipilih."
            } else {
                "${selectedBinUris.size} file BIN dipilih."
            }
            return
        }

        val uri = data?.data ?: return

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
        } else if (requestCode == pickEditedDdsDir) {
            editedDdsDirUri = uri
            try {
                val flags = data!!.flags and
                    (Intent.FLAG_GRANT_READ_URI_PERMISSION or
                     Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                contentResolver.takePersistableUriPermission(uri, flags)
            } catch (e: Exception) {
                editedDdsDirUri = null
                status.text = "Izin folder DDS gagal disimpan: ${e.message}"
            }
            if (editedDdsDirUri != null) {
                status.text = "Folder DDS modifikasi dipilih."
            }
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
        if (ddsScanning || ddsExporting || ddsImporting) return

        scanCancelled = false
        ddsScanning = true
        ddsResults.clear()
        displayedDdsResults.clear()
        selectedDdsKeys.clear()
        selectedDdsResult = null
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
        if (ddsScanning || ddsExporting || ddsImporting) {
            status.text = "Tunggu proses sebelumnya selesai."
            return
        }

        val selected = if (selectedDdsKeys.isNotEmpty()) {
            ddsResults.filter {
                selectedDdsKeys.contains(Pair(it.index, it.offset))
            }
        } else {
            listOfNotNull(selectedDdsResult)
        }

        if (selected.isEmpty()) {
            status.text = "Centang DDS atau pilih satu DDS terlebih dahulu."
            return
        }

        val source = imgUri ?: return
        val target = outUri ?: run {
            status.text = "Pilih folder output terlebih dahulu."
            return
        }

        ddsExporting = true
        status.text = "Menyiapkan ekspor ${selected.size} DDS..."

        Thread {
            val successes = mutableListOf<String>()
            val failures = mutableListOf<String>()

            try {
                val dir = android.provider.DocumentsContract
                    .buildDocumentUriUsingTree(
                        target,
                        android.provider.DocumentsContract.getTreeDocumentId(target)
                    )

                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")

                try {
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        selected.forEachIndexed { position, result ->
                            var tempFile: File? = null

                            runOnUiThread {
                                status.text =
                                    "Ekspor DDS ${position + 1}/${selected.size}: BIN ${result.index}"
                            }

                            try {
                                tempFile = File.createTempFile(
                                    "pes_export_", ".dds", cacheDir
                                )

                                DdsScanner.extract(channel, result, tempFile)

                                val name =
                                    "unnamed_${result.index}_${result.width}x${result.height}.dds"

                                val doc = android.provider.DocumentsContract
                                    .createDocument(
                                        contentResolver,
                                        dir,
                                        "application/octet-stream",
                                        name
                                    ) ?: throw Exception("Gagal membuat file output")

                                contentResolver.openOutputStream(doc, "w")?.use { output ->
                                    FileInputStream(tempFile).use { input ->
                                        input.copyTo(output, 64 * 1024)
                                    }
                                } ?: throw Exception("Gagal membuka file output")

                                successes.add(name)
                            } catch (e: Exception) {
                                failures.add(
                                    "BIN ${result.index}, offset ${result.offset}: ${e.message}"
                                )
                            } finally {
                                tempFile?.delete()
                            }
                        }
                    }
                } finally {
                    pfd.close()
                }

                runOnUiThread {
                    status.text = buildString {
                        append("Ekspor DDS selesai.")
                        append("\nBerhasil: ${successes.size}")
                        append("\nGagal: ${failures.size}")
                        if (successes.isNotEmpty()) {
                            append("\n\n")
                            append(successes.take(8).joinToString("\n"))
                        }
                        if (failures.isNotEmpty()) {
                            append("\n\n")
                            append(failures.take(8).joinToString("\n"))
                        }
                        if (successes.size + failures.size > 16) {
                            append("\n...dan item lainnya.")
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Ekspor DDS gagal: ${e.message}"
                }
            } finally {
                runOnUiThread {
                    ddsExporting = false
                }
            }
        }.start()
    }


    private fun chooseEditedDdsFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickEditedDdsDir)
    }


    private fun importSelectedBinFiles() {
        if (ddsScanning || ddsExporting || ddsImporting) {
            status.text = "Tunggu proses lain selesai."
            return
        }

        val source = imgUri ?: run {
            status.text = "Pilih IMG asli terlebih dahulu."
            return
        }
        val backupFolder = outUri ?: run {
            status.text = "Pilih folder hasil untuk backup IMG."
            return
        }
        val uris = selectedBinUris
        if (uris.isEmpty()) {
            status.text = "Pilih file BIN terlebih dahulu."
            return
        }

        ddsImporting = true
        status.text = "Memvalidasi BIN dan membangun IMG..."

        Thread {
            val temps = mutableListOf<File>()
            var backupUri: Uri? = null
            var backupComplete = false

            try {
                val replacements = linkedMapOf<Long, File>()
                val projection = arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)

                for (uri in uris) {
                    val name = contentResolver.query(
                        uri, projection, null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: throw Exception("Nama file BIN tidak terbaca.")

                    val match = Regex(
                        "^(?:.*[_-])?([0-9]+)\\.bin$", RegexOption.IGNORE_CASE
                    ).matchEntire(name)
                        ?: throw Exception(
                            "Nama '$name' tidak valid. Gunakan contoh unnamed_1846.bin atau 1846.bin."
                        )

                    val index = match.groupValues[1].toLongOrNull()
                        ?: throw Exception("Indeks pada $name terlalu besar.")

                    if (replacements.containsKey(index)) {
                        throw Exception("Indeks $index dipilih lebih dari sekali.")
                    }

                    val temp = File.createTempFile(
                        "pes_bin_${index}_", ".bin", cacheDir
                    )
                    temps.add(temp)

                    contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { output ->
                            input.copyTo(output, 1024 * 1024)
                        }
                    } ?: throw Exception("Gagal membaca $name.")

                    if (temp.length() <= 0L) {
                        throw Exception("$name kosong.")
                    }
                    replacements[index] = temp
                }

                val imgFile = File.createTempFile(
                    "pes_bin_rebuilt_", ".img", cacheDir
                )
                temps.add(imgFile)

                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membaca IMG asli.")
                try {
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        FileOutputStream(imgFile).use { output ->
                            AfsRebuilder.buildMany(channel, replacements, output)
                        }
                    }
                } finally {
                    pfd.close()
                }

                if (imgFile.length() < 8L) {
                    throw Exception("IMG hasil rebuild tidak valid.")
                }

                FileInputStream(imgFile).use { input ->
                    val magic = ByteArray(4)
                    var pos = 0
                    while (pos < 4) {
                        val n = input.read(magic, pos, 4 - pos)
                        if (n < 0) throw Exception("Header IMG terpotong.")
                        pos += n
                    }
                    if (!magic.contentEquals(
                        byteArrayOf(0x41, 0x46, 0x53, 0x00)
                    )) throw Exception("Header IMG hasil salah.")
                }

                val treeId =
                    android.provider.DocumentsContract.getTreeDocumentId(backupFolder)
                val parent =
                    android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        backupFolder, treeId
                    )
                val backupName =
                    "PES2013_backup_${System.currentTimeMillis()}.img"

                backupUri = android.provider.DocumentsContract.createDocument(
                    contentResolver, parent,
                    "application/octet-stream", backupName
                ) ?: throw Exception("Gagal membuat backup IMG.")

                val originalPfd =
                    contentResolver.openFileDescriptor(source, "r")
                        ?: throw Exception("Tidak bisa memeriksa IMG asli.")
                val originalSize = try {
                    originalPfd.statSize
                } finally {
                    originalPfd.close()
                }

                val backupBytes =
                    contentResolver.openInputStream(source)?.use { input ->
                        contentResolver.openOutputStream(backupUri!!, "w")?.use {
                            output -> input.copyTo(output, 1024 * 1024)
                        } ?: throw Exception("Gagal menulis backup.")
                    } ?: throw Exception("Gagal membaca IMG untuk backup.")

                if (originalSize >= 0L && backupBytes != originalSize) {
                    throw Exception("Ukuran backup tidak cocok.")
                }
                backupComplete = true

                val written =
                    contentResolver.openOutputStream(source, "rwt")?.use { output ->
                        imgFile.inputStream().use { input ->
                            val count = input.copyTo(output, 1024 * 1024)
                            output.flush()
                            count
                        }
                    } ?: throw Exception("IMG tidak mendukung penulisan.")

                if (written != imgFile.length()) {
                    throw Exception("Penulisan IMG tidak lengkap.")
                }

                runOnUiThread {
                    status.text = "IMPORT BIN BERHASIL!\n" +
                        "BIN diganti: ${replacements.size}\n" +
                        "Backup: $backupName\n" +
                        "Ukuran IMG: $written byte"
                }
            } catch (e: Exception) {
                if (!backupComplete && backupUri != null) {
                    try {
                        android.provider.DocumentsContract.deleteDocument(
                            contentResolver, backupUri!!
                        )
                    } catch (_: Exception) {}
                }
                runOnUiThread {
                    status.text = "IMPORT BIN GAGAL: ${e.message}"
                }
            } finally {
                temps.forEach { it.delete() }
                runOnUiThread { ddsImporting = false }
            }
        }.start()
    }

    private fun importEditedDdsBatch() {
        if (ddsScanning || ddsExporting || ddsImporting) {
            status.text = "Tunggu proses sebelumnya selesai."
            return
        }

        val selected = if (selectedDdsKeys.isNotEmpty()) {
            ddsResults.filter {
                Pair(it.index, it.offset) in selectedDdsKeys
            }
        } else {
            listOfNotNull(selectedDdsResult)
        }

        if (selected.isEmpty()) {
            status.text = "Centang DDS yang ingin diimpor."
            return
        }

        val source = imgUri ?: run {
            status.text = "Pilih IMG asli terlebih dahulu."
            return
        }
        val folder = editedDdsDirUri ?: run {
            status.text = "Pilih folder DDS modifikasi terlebih dahulu."
            return
        }
        val backupFolder = outUri ?: run {
            status.text = "Pilih folder output untuk menyimpan backup IMG."
            return
        }

        val expectedNames = selected.map {
            "unnamed_${it.index}_${it.width}x${it.height}.dds"
        }

        if (expectedNames.distinct().size != expectedNames.size) {
            status.text =
                "GAGAL: Ada nama DDS ekspor yang duplikat. Pilih DDS secara terpisah."
            return
        }

        ddsImporting = true
        status.text = "Memvalidasi file DDS dan menyiapkan rebuild..."

        Thread {
            val temporaryFiles = mutableListOf<File>()
            var backupUri: Uri? = null
            var backupComplete = false

            try {
                // Daftar file langsung di dalam folder DDS yang dipilih.
                val treeId =
                    android.provider.DocumentsContract.getTreeDocumentId(folder)
                val childrenUri =
                    android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                        folder, treeId
                    )

                val filesByName = mutableMapOf<String, MutableList<Uri>>()
                val projection = arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
                )

                contentResolver.query(
                    childrenUri, projection, null, null, null
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID
                    )
                    val nameColumn = cursor.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    )
                    val mimeColumn = cursor.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
                    )

                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameColumn) ?: continue
                        val mime = cursor.getString(mimeColumn) ?: ""
                        if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                            continue
                        }

                        val documentId = cursor.getString(idColumn)
                        val fileUri =
                            android.provider.DocumentsContract.buildDocumentUriUsingTree(
                                folder, documentId
                            )
                        filesByName.getOrPut(name) { mutableListOf() }.add(fileUri)
                    }
                } ?: throw Exception("Tidak bisa membaca isi folder DDS.")

                // Validasi semua nama sebelum membuat BIN pengganti.
                val matchedUris = mutableMapOf<String, Uri>()
                for (name in expectedNames) {
                    val matches = filesByName[name] ?: emptyList()
                    if (matches.isEmpty()) {
                        throw Exception("File DDS tidak ditemukan: $name")
                    }
                    if (matches.size != 1) {
                        throw Exception("Nama file DDS ambigu: $name")
                    }
                    matchedUris[name] = matches.single()
                }

                val replacementsByBin = linkedMapOf<Long, File>()

                // Bangun ulang tiap BIN satu kali, meskipun berisi banyak DDS.
                val groups = selected.groupBy { it.index }.toSortedMap()

                val pfdRead = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membaca IMG asli.")

                try {
                    FileInputStream(pfdRead.fileDescriptor).channel.use { channel ->
                        channel.position(0)
                        val magic = ByteArray(4)
                        readFully(channel, ByteBuffer.wrap(magic))

                        if (!magic.contentEquals(
                            byteArrayOf(0x41, 0x46, 0x53, 0x00)
                        )) throw Exception("Header IMG bukan AFS.")

                        channel.position(4)
                        val count = readU32(channel)

                        for ((binIndex, results) in groups) {
                            if (binIndex < 0 || binIndex >= count) {
                                throw Exception("Indeks BIN tidak valid: $binIndex")
                            }

                            channel.position(8L + binIndex * 8L)
                            val binStart = readU32(channel)
                            val binSize = readU32(channel)

                            if (binStart > channel.size() ||
                                binSize > channel.size() - binStart) {
                                throw Exception("Offset/ukuran BIN $binIndex tidak valid.")
                            }

                            val replacements = mutableListOf<Pair<DdsResult, File>>()

                            for (result in results) {
                                val name =
                                    "unnamed_${result.index}_${result.width}x${result.height}.dds"
                                val editedFile = File.createTempFile(
                                    "pes_batch_edited_", ".dds", cacheDir
                                )
                                temporaryFiles.add(editedFile)

                                val inputUri = matchedUris[name]
                                    ?: throw Exception("File tidak cocok: $name")

                                contentResolver.openInputStream(inputUri)?.use { input ->
                                    editedFile.outputStream().use { output ->
                                        input.copyTo(output, 65536)
                                    }
                                } ?: throw Exception("Tidak bisa membaca $name")

                                if (!editedFile.isFile || editedFile.length() == 0L) {
                                    throw Exception("DDS kosong: $name")
                                }

                                replacements.add(result to editedFile)
                            }

                            val rebuiltBin = File.createTempFile(
                                "pes_batch_bin_", ".bin", cacheDir
                            )
                            temporaryFiles.add(rebuiltBin)

                            DdsReplacer.replaceMany(
                                channel, binStart, binSize,
                                replacements, rebuiltBin
                            )

                            replacementsByBin[binIndex] = rebuiltBin
                        }
                    }
                } finally {
                    pfdRead.close()
                }

                // Bangun IMG lengkap satu kali setelah seluruh BIN berhasil.
                val imgFile = File.createTempFile(
                    "pes_batch_rebuilt_", ".img", cacheDir
                )
                temporaryFiles.add(imgFile)

                val pfdBuild = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membaca ulang IMG asli.")

                try {
                    FileInputStream(pfdBuild.fileDescriptor).channel.use { channel ->
                        FileOutputStream(imgFile).use { output ->
                            AfsRebuilder.buildMany(
                                channel, replacementsByBin, output
                            )
                        }
                    }
                } finally {
                    pfdBuild.close()
                }

                if (!imgFile.isFile || imgFile.length() < 8L) {
                    throw Exception("IMG hasil rebuild kosong atau tidak lengkap.")
                }

                FileInputStream(imgFile).use { input ->
                    val magic = ByteArray(4)
                    var position = 0
                    while (position < magic.size) {
                        val n = input.read(magic, position, magic.size - position)
                        if (n < 0) throw Exception("Header IMG hasil terpotong.")
                        position += n
                    }
                    if (!magic.contentEquals(
                        byteArrayOf(0x41, 0x46, 0x53, 0x00)
                    )) throw Exception("Validasi header IMG hasil gagal.")
                }

                // Buat backup lengkap sebelum IMG asli boleh ditimpa.
                val backupTreeId =
                    android.provider.DocumentsContract.getTreeDocumentId(backupFolder)
                val backupParent =
                    android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        backupFolder, backupTreeId
                    )
                val backupName = "PES2013_backup_${System.currentTimeMillis()}.img"

                backupUri = android.provider.DocumentsContract.createDocument(
                    contentResolver,
                    backupParent,
                    "application/octet-stream",
                    backupName
                ) ?: throw Exception("Gagal membuat file backup IMG.")

                val originalPfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa memeriksa ukuran IMG asli.")
                val originalSize = try {
                    originalPfd.statSize
                } finally {
                    originalPfd.close()
                }

                val copiedBackup = contentResolver.openInputStream(source)?.use { input ->
                    contentResolver.openOutputStream(backupUri!!, "w")?.use { output ->
                        input.copyTo(output, 1024 * 1024)
                    } ?: throw Exception("Tidak bisa menulis backup IMG.")
                } ?: throw Exception("Tidak bisa membaca IMG untuk backup.")

                if (originalSize >= 0L && copiedBackup != originalSize) {
                    throw Exception(
                        "Backup tidak lengkap: $copiedBackup dari $originalSize byte."
                    )
                }
                backupComplete = true

                // Tahap terakhir: timpa IMG asli hanya setelah backup lengkap.
                val copiedImg = contentResolver.openOutputStream(source, "rwt")?.use {
                    output ->
                    imgFile.inputStream().use { input ->
                        val copied = input.copyTo(output, 1024 * 1024)
                        output.flush()
                        copied
                    }
                } ?: throw Exception("Penyedia file tidak mendukung penulisan IMG.")

                if (copiedImg != imgFile.length()) {
                    throw Exception("Penulisan IMG tidak lengkap.")
                }

                runOnUiThread {
                    status.text =
                        "IMPORT BATCH BERHASIL!\n" +
                        "DDS diganti: ${selected.size}\n" +
                        "BIN dibangun ulang: ${groups.size}\n" +
                        "Backup: $backupName\n" +
                        "Ukuran IMG: $copiedImg byte"
                }
            } catch (e: Exception) {
                if (!backupComplete && backupUri != null) {
                    try {
                        android.provider.DocumentsContract.deleteDocument(
                            contentResolver, backupUri!!
                        )
                    } catch (_: Exception) {}
                }

                runOnUiThread {
                    status.text = "IMPORT BATCH GAGAL: ${e.message}"
                }
            } finally {
                temporaryFiles.forEach { it.delete() }
                runOnUiThread { ddsImporting = false }
            }
        }.start()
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
            android.R.layout.simple_list_item_multiple_choice,
            rows
        )
        entriesList.clearChoices()
        displayedEntries.forEachIndexed { position, entry ->
            entriesList.setItemChecked(
                position,
                selectedBinIndices.contains(entry.index)
            )
        }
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
        ddsList?.clearChoices()
        displayedDdsResults.forEachIndexed { position, result ->
            ddsList?.setItemChecked(
                position,
                selectedDdsKeys.contains(Pair(result.index, result.offset))
            )
        }
    }

    private fun extractOne() {
        val source = imgUri ?: return
        val target = outUri ?: run {
            status.text = "Pilih folder output terlebih dahulu."
            return
        }

        val indices = if (selectedBinIndices.isNotEmpty()) {
            selectedBinIndices.sorted()
        } else {
            val idx = indexInput.text.toString().toLongOrNull()
            if (idx == null || idx < 0 || idx > 1000000) {
                status.text = "Indeks tidak valid"
                return
            }
            listOf(idx)
        }

        extractButton.isEnabled = false
        status.text = "Menyiapkan ekstraksi ${indices.size} BIN..."

        Thread {
            val successes = mutableListOf<String>()
            val failures = mutableListOf<String>()

            try {
                val pfd = contentResolver.openFileDescriptor(source, "r")
                    ?: throw Exception("Tidak bisa membuka IMG")

                try {
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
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
                        val fileLength = channel.size()

                        val dir = android.provider.DocumentsContract
                            .buildDocumentUriUsingTree(
                                target,
                                android.provider.DocumentsContract.getTreeDocumentId(target)
                            )

                        indices.forEachIndexed { position, idx ->
                            runOnUiThread {
                                status.text =
                                    "Mengekstrak BIN ${position + 1}/${indices.size}: $idx"
                            }

                            try {
                                if (idx < 0 || idx >= count) {
                                    throw Exception("Indeks di luar batas")
                                }

                                channel.position(8L + idx * 8L)
                                val offset = readU32(channel)
                                val size = readU32(channel)

                                if (offset > fileLength ||
                                    size > fileLength - offset
                                ) {
                                    throw Exception("Offset/ukuran tidak valid")
                                }

                                val name = "unnamed_${idx}.bin"
                                val doc = android.provider.DocumentsContract
                                    .createDocument(
                                        contentResolver,
                                        dir,
                                        "application/octet-stream",
                                        name
                                    ) ?: throw Exception("Gagal membuat file")

                                channel.position(offset)

                                contentResolver.openOutputStream(doc, "w")?.use { os ->
                                    BufferedOutputStream(os).use { out ->
                                        val buf = ByteArray(1024 * 1024)
                                        var remaining = size

                                        while (remaining > 0) {
                                            val n = minOf(
                                                buf.size.toLong(),
                                                remaining
                                            ).toInt()

                                            readFully(
                                                channel,
                                                ByteBuffer.wrap(buf, 0, n)
                                            )
                                            out.write(buf, 0, n)
                                            remaining -= n
                                        }
                                    }
                                } ?: throw Exception("Gagal membuka file output")

                                successes.add("$name ($size byte)")
                            } catch (e: Exception) {
                                failures.add("BIN $idx: ${e.message}")
                            }
                        }
                    }
                } finally {
                    pfd.close()
                }

                runOnUiThread {
                    status.text = buildString {
                        append("Ekstraksi selesai.\nBerhasil: ${successes.size}")
                        append("\nGagal: ${failures.size}")
                        if (successes.isNotEmpty()) {
                            append("\n\n")
                            append(successes.take(8).joinToString("\n"))
                        }
                        if (failures.isNotEmpty()) {
                            append("\n\n")
                            append(failures.take(8).joinToString("\n"))
                        }
                        if (successes.size + failures.size > 16) {
                            append("\n...dan item lainnya.")
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Ekstraksi gagal: ${e.message}"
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
