package com.pes2013.imgtool

import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

object AfsRebuilder {

    private data class Entry(
        val index: Int,
        val oldOffset: Long,
        val oldSize: Long,
        var newOffset: Long = 0,
        var newSize: Long = 0
    )

    private const val ALIGN = 2048L
    private const val META_GAP = 960L
    private const val BUFFER_SIZE = 1024 * 1024

    fun build(
        source: FileChannel,
        replacementIndex: Long,
        replacementFile: File,
        output: OutputStream
    ) {
        buildMany(source, mapOf(replacementIndex to replacementFile), output)
    }

    fun buildMany(
        source: FileChannel,
        replacements: Map<Long, File>,
        output: OutputStream
    ) {
        fun readAt(position: Long, size: Int): ByteArray {
            val buffer = ByteBuffer.allocate(size)
            var pos = position
            while (buffer.hasRemaining()) {
                val n = source.read(buffer, pos)
                if (n <= 0) throw Exception("Gagal membaca IMG")
                pos += n
            }
            return buffer.array()
        }

        fun writeU32(value: Long) {
            if (value < 0 || value > 0xFFFFFFFFL)
                throw Exception("Offset IMG melebihi batas AFS")
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(value.toInt())
            output.write(b.array())
        }

        fun padTo(target: Long, current: Long): Long {
            if (target < current) throw Exception("Offset rebuild tidak valid")
            var remaining = target - current
            val zeros = ByteArray(8192)
            while (remaining > 0) {
                val n = minOf(remaining, zeros.size.toLong()).toInt()
                output.write(zeros, 0, n)
                remaining -= n
            }
            return target
        }

        fun copySource(start: Long, length: Long) {
            val buffer = ByteBuffer.allocate(BUFFER_SIZE)
            var pos = start
            var remaining = length

            while (remaining > 0) {
                buffer.clear()
                buffer.limit(minOf(remaining, BUFFER_SIZE.toLong()).toInt())
                val n = source.read(buffer, pos)
                if (n <= 0) throw Exception("Gagal menyalin data IMG")
                output.write(buffer.array(), 0, n)
                pos += n
                remaining -= n
            }
        }

        val fileSize = source.size()
        val header = readAt(0, 8)
        if (!header.copyOfRange(0, 4).contentEquals(
                byteArrayOf(0x41, 0x46, 0x53, 0x00)
            )
        ) throw Exception("File bukan AFS")

        val count = ByteBuffer.wrap(header, 4, 4)
            .order(ByteOrder.LITTLE_ENDIAN).int

        if (count <= 0 || count > 100000)
            throw Exception("Jumlah entry AFS tidak valid")

        val entries = ArrayList<Entry>(count)
        var maxEnd = 0L

        for (i in 0 until count) {
            val b = ByteBuffer.wrap(readAt(8L + i * 8L, 8))
                .order(ByteOrder.LITTLE_ENDIAN)
            val offset = b.int.toLong() and 0xFFFFFFFFL
            val size = b.int.toLong() and 0xFFFFFFFFL

            if (offset > fileSize || size > fileSize - offset)
                throw Exception("Entry $i berada di luar IMG")

            entries.add(Entry(i, offset, size))
            maxEnd = maxOf(maxEnd, offset + size)
        }

        if (replacements.isEmpty())
            throw Exception("Daftar BIN pengganti kosong")

        for ((index, file) in replacements) {
            if (index < 0 || index >= count)
                throw Exception("Indeks BIN tidak valid: $index")
            if (!file.isFile || file.length() <= 0)
                throw Exception("File BIN pengganti tidak valid: $index")
        }

        val metadataStart = maxEnd + META_GAP
        if (metadataStart > fileSize)
            throw Exception("Lokasi metadata tidak valid")

        val metadataLength = fileSize - metadataStart
        if (metadataLength != 6912L * 48L)
            throw Exception("Ukuran metadata tidak sesuai: $metadataLength byte")

        val sorted = entries.sortedBy { it.oldOffset }

        for (i in 1 until sorted.size) {
            val previous = sorted[i - 1]
            if (previous.oldOffset + previous.oldSize > sorted[i].oldOffset)
                throw Exception("Data BIN saling bertumpuk")
        }



        var cursor = ((8L + count * 8L + ALIGN - 1) / ALIGN) * ALIGN

        for (entry in sorted) {
            cursor = ((cursor + ALIGN - 1) / ALIGN) * ALIGN
            entry.newOffset = cursor
            entry.newSize = replacements[entry.index.toLong()]?.length() ?: entry.oldSize
            cursor += entry.newSize
        }

        if (cursor > 0xFFFFFFFFL)
            throw Exception("IMG hasil terlalu besar untuk format AFS")

        val byIndex = entries.sortedBy { it.index }

        output.write(header)
        for (entry in byIndex) {
            writeU32(entry.newOffset)
            writeU32(entry.newSize)
        }

        var outputPosition = 8L + count * 8L
        outputPosition = padTo(sorted.first().newOffset, outputPosition)

        for (entry in sorted) {
            outputPosition = padTo(entry.newOffset, outputPosition)

            val replacement = replacements[entry.index.toLong()]
            if (replacement != null) {
                FileInputStream(replacement).use { input ->
                    input.copyTo(output, BUFFER_SIZE)
                }
            } else {
                copySource(entry.oldOffset, entry.oldSize)
            }

            outputPosition += entry.newSize
        }

        val gap = readAt(maxEnd, META_GAP.toInt())
        output.write(gap)

        copySource(metadataStart, metadataLength)
        output.flush()
        }
}
