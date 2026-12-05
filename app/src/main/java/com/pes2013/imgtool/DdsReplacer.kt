package com.pes2013.imgtool

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

object DdsReplacer {
    private const val CHUNK = 65536

    private data class Meta(
        val width: Int, val height: Int, val format: String,
        val mipmaps: Int, val size: Long
    )

    fun replace(
        source: FileChannel,
        binStart: Long,
        binSize: Long,
        result: DdsResult,
        editedDds: File,
        output: File
    ) {
        val meta = readMeta(editedDds)
        if (meta.width != result.width || meta.height != result.height ||
            meta.format != result.format || meta.mipmaps != result.mipmaps ||
            meta.size != result.size || editedDds.length() != result.size) {
            throw Exception(
                "DDS pengganti harus sama resolusi, format, mipmap, dan ukuran sumber"
            )
        }

        if (result.compressed) {
            replaceZlib(source, binStart, binSize, result, editedDds, output)
        } else {
            val rel = result.offset - binStart
            if (rel < 0 || rel > binSize || result.size > binSize - rel) {
                throw Exception("Posisi DDS di luar BIN")
            }
            FileOutputStream(output).use { out ->
                copyChannel(source, binStart, rel, out)
                FileInputStream(editedDds).use { it.copyTo(out, CHUNK) }
                copyChannel(source, binStart + rel + result.size,
                    binSize - rel - result.size, out)
            }
        }
    }

    private fun readMeta(file: File): Meta {
        if (!file.isFile || file.length() < 128) {
            throw Exception("File DDS tidak valid")
        }
        val b = ByteArray(128)
        FileInputStream(file).use { input ->
            var p = 0
            while (p < b.size) {
                val n = input.read(b, p, b.size - p)
                if (n < 0) throw Exception("Header DDS terpotong")
                p += n
            }
        }
        if (b[0] != 68.toByte() || b[1] != 68.toByte() ||
            b[2] != 83.toByte() || b[3] != 32.toByte()) {
            throw Exception("Magic DDS tidak ditemukan")
        }
        val h = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        if (h.getInt(4) != 124 || h.getInt(76) != 32) {
            throw Exception("Header DDS tidak valid")
        }
        val height = h.getInt(12)
        val width = h.getInt(16)
        val mipmaps = h.getInt(28).coerceAtLeast(1)
        val format = String(b, 84, 4, Charsets.US_ASCII)
        if (width !in 1..16384 || height !in 1..16384) {
            throw Exception("Resolusi DDS tidak valid")
        }
        val block = when (format) {
            "DXT1" -> 8L
            "DXT3", "DXT5" -> 16L
            else -> throw Exception("Format belum didukung: $format")
        }
        var w = width
        var hh = height
        var size = 128L
        repeat(mipmaps.coerceAtMost(16)) {
            size += ((w + 3) / 4).toLong() * ((hh + 3) / 4) * block
            w = (w / 2).coerceAtLeast(1)
            hh = (hh / 2).coerceAtLeast(1)
        }
        if (file.length() != size) {
            throw Exception("Panjang file DDS tidak sesuai ukuran header")
        }
        return Meta(width, height, format, mipmaps, size)
    }

    private fun replaceZlib(
        source: FileChannel, binStart: Long, binSize: Long,
        result: DdsResult, edited: File, output: File
    ) {
        val raw = result.tempFile
            ?: throw Exception("File dekompresi sementara tidak ditemukan")
        if (!raw.isFile || result.offset < 0 ||
            result.offset > raw.length() ||
            result.size > raw.length() - result.offset) {
            throw Exception("Posisi DDS di data dekompresi tidak valid")
        }
        if (binSize < 16) throw Exception("Header ZLIB BIN tidak lengkap")

        val compressedLength = zlibLength(source, binStart + 16, binSize - 16)
        val suffix = binStart + 16 + compressedLength
        val end = binStart + binSize
        if (suffix > end) throw Exception("Batas ZLIB tidak valid")

        val changed = File.createTempFile("pes_changed_", ".raw", output.parentFile)
        val zipped = File.createTempFile("pes_zipped_", ".zlib", output.parentFile)
        try {
            FileOutputStream(changed).use { out ->
                FileInputStream(raw).use { input ->
                    copyStream(input, out, result.offset)
                }
                FileInputStream(edited).use { it.copyTo(out, CHUNK) }
                FileInputStream(raw).use { input ->
                    skipFully(input, result.offset + result.size)
                    input.copyTo(out, CHUNK)
                }
            }
            FileOutputStream(zipped).use { fileOut ->
                DeflaterOutputStream(fileOut).use { z ->
                    FileInputStream(changed).use { it.copyTo(z, CHUNK) }
                }
            }
            FileOutputStream(output).use { out ->
                // Baca header BIN asli
                val header = ByteArray(16)
                val bb = ByteBuffer.wrap(header)
                var pos = binStart

                while (bb.hasRemaining()) {
                    val n = source.read(bb, pos)
                    if (n <= 0) throw Exception("Gagal membaca header BIN")
                    pos += n
                }

                // Perbarui panjang stream ZLIB pada offset 8
                if (zipped.length() > Int.MAX_VALUE) {
                    throw Exception("Ukuran ZLIB terlalu besar")
                }

                ByteBuffer.wrap(header)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(8, zipped.length().toInt())

                out.write(header)

                // Tulis ZLIB baru
                FileInputStream(zipped).use {
                    it.copyTo(out, CHUNK)
                }

                // Pertahankan trailer asli
                copyChannel(source, suffix, end - suffix, out)
            }
        } finally {
            changed.delete()
            zipped.delete()
        }
    }

    private fun zlibLength(source: FileChannel, start: Long, length: Long): Long {
        val inflater = Inflater()
        val input = ByteArray(CHUNK)
        val output = ByteArray(CHUNK)
        var pos = start
        val end = start + length
        try {
            while (!inflater.finished()) {
                if (inflater.needsInput()) {
                    if (pos >= end) throw Exception("Stream ZLIB terpotong")
                    val count = minOf(input.size.toLong(), end - pos).toInt()
                    val bb = ByteBuffer.wrap(input, 0, count)
                    var p = pos
                    while (bb.hasRemaining()) {
                        val n = source.read(bb, p)
                        if (n <= 0) throw Exception("Gagal membaca ZLIB")
                        p += n
                    }
                    inflater.setInput(input, 0, count)
                    pos += count
                }
                val n = inflater.inflate(output)
                if (n == 0 && !inflater.finished()) {
                    if (inflater.needsDictionary()) throw Exception("ZLIB memerlukan dictionary")
                    if (!inflater.needsInput()) throw Exception("Stream ZLIB rusak")
                }
            }
            return inflater.bytesRead
        } finally {
            inflater.end()
        }
    }

    private fun copyChannel(
        source: FileChannel, position: Long, length: Long, out: OutputStream
    ) {
        if (length < 0) throw Exception("Panjang data tidak valid")
        val buf = ByteArray(CHUNK)
        var pos = position
        var left = length
        while (left > 0) {
            val count = minOf(buf.size.toLong(), left).toInt()
            val bb = ByteBuffer.wrap(buf, 0, count)
            var p = pos
            while (bb.hasRemaining()) {
                val n = source.read(bb, p)
                if (n <= 0) throw Exception("Data BIN terpotong")
                p += n
            }
            out.write(buf, 0, count)
            pos += count
            left -= count
        }
    }

    private fun copyStream(input: InputStream, out: OutputStream, length: Long) {
        val buf = ByteArray(CHUNK)
        var left = length
        while (left > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw Exception("Data sumber terpotong")
            out.write(buf, 0, n)
            left -= n
        }
    }

    private fun skipFully(input: InputStream, amount: Long) {
        var left = amount
        while (left > 0) {
            val n = input.skip(left)
            if (n > 0) left -= n
            else {
                if (input.read() < 0) throw Exception("Data sumber terpotong")
                left--
            }
        }
    }
}
