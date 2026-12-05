
package com.pes2013.imgtool

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.DataFormatException
import java.util.zip.Inflater

data class DdsResult(
    val index: Long,
    val offset: Long,
    val width: Int,
    val height: Int,
    val format: String,
    val mipmaps: Int,
    val size: Long,
    val compressed: Boolean,
    val tempFile: File? = null
)

object DdsScanner {

    private const val CHUNK = 1024 * 1024
    private const val MAX_INFLATED = 512L * 1024 * 1024
    private const val ZLIB_OFFSET = 16L

    fun scanEntry(
        source: FileChannel,
        index: Long,
        start: Long,
        length: Long,
        tempDir: File,
        onFound: (DdsResult) -> Unit,
        onProgress: (Long) -> Unit = {},
        shouldCancel: () -> Boolean = { false }
    ) {
        if (start < 0 || length <= 0 || start > source.size() ||
            length > source.size() - start
        ) return

        scanRaw(source, index, start, length, onFound, onProgress, shouldCancel)

        if (length > ZLIB_OFFSET + 2) {
            scanZlib(
                source,
                index,
                start + ZLIB_OFFSET,
                length - ZLIB_OFFSET,
                tempDir,
                onFound,
                shouldCancel
            )
        }
    }

    private fun scanRaw(
        source: FileChannel,
        index: Long,
        start: Long,
        length: Long,
        onFound: (DdsResult) -> Unit,
        onProgress: (Long) -> Unit,
        shouldCancel: () -> Boolean
    ) {
        val end = start + length
        val buffer = ByteArray(CHUNK + 127)
        var position = start

        while (position + 128 <= end && !shouldCancel()) {
            val count = minOf(
                buffer.size.toLong(),
                end - position
            ).toInt()

            val bb = ByteBuffer.wrap(buffer, 0, count)
            var readPosition = position

            while (bb.hasRemaining()) {
                val n = source.read(bb, readPosition)
                if (n <= 0) return
                readPosition += n
            }

            val scanLimit = count - 127

            for (i in 0 until scanLimit) {
                val result = parseDds(buffer, i) ?: continue

                if (result.size <= end - (position + i)) {
                    onFound(
                        result.copy(
                            index = index,
                            offset = position + i,
                            compressed = false
                        )
                    )
                }
            }

            val advance = count - 127
            position += advance

            onProgress(position - start)
        }
    }

    private fun scanZlib(
        source: FileChannel,
        index: Long,
        zlibStart: Long,
        zlibLength: Long,
        tempDir: File,
        onFound: (DdsResult) -> Unit,
        shouldCancel: () -> Boolean
    ) {
        if (zlibLength < 2) return

        val first = ByteBuffer.allocate(2)
        var got = 0
        while (first.hasRemaining()) {
            val n = source.read(first, zlibStart + got)
            if (n <= 0) return
            got += n
        }
        first.flip()

        val a = first.get().toInt() and 255
        val b = first.get().toInt() and 255

        if (a != 0x78 || !validZlib(a, b)) return

        if (!tempDir.exists()) tempDir.mkdirs()

        val temp = File.createTempFile("pes_dds_", ".tmp", tempDir)
        val inflater = Inflater()
        val inputBuffer = ByteArray(64 * 1024)
        val outputBuffer = ByteArray(64 * 1024)

        var inputPosition = zlibStart
        val end = zlibStart + zlibLength
        var totalOutput = 0L
        var success = false
        var foundDds = false

        try {
            FileOutputStream(temp).buffered().use { output ->

                while (!inflater.finished() && !shouldCancel()) {

                    if (inflater.needsInput()) {
                        if (inputPosition >= end) break

                        val count = minOf(
                            inputBuffer.size.toLong(),
                            end - inputPosition
                        ).toInt()

                        val bb = ByteBuffer.wrap(inputBuffer, 0, count)
                        var readPosition = inputPosition

                        while (bb.hasRemaining()) {
                            val n = source.read(bb, readPosition)
                            if (n <= 0) break
                            readPosition += n
                        }

                        val actual = (readPosition - inputPosition).toInt()
                        if (actual <= 0) break

                        inflater.setInput(inputBuffer, 0, actual)
                        inputPosition += actual
                    }

                    val produced = inflater.inflate(outputBuffer)

                    if (produced > 0) {
                        totalOutput += produced

                        if (totalOutput > MAX_INFLATED) {
                            throw DataFormatException(
                                "Ukuran dekompresi melewati batas"
                            )
                        }

                        output.write(outputBuffer, 0, produced)

                    } else if (
                        inflater.needsDictionary() ||
                        inflater.needsInput()
                    ) {
                        continue
                    } else {
                        break
                    }
                }

                success = inflater.finished()
            }

            if (success) {
                scanTemp(temp, index, shouldCancel) { result ->
                    foundDds = true
                    onFound(result)
                }
            }

        } catch (_: Exception) {
            success = false
        } finally {
            inflater.end()
        }

        if (!success || !foundDds || temp.length() == 0L) {
            temp.delete()
        }
    }

    private fun scanTemp(
        temp: File,
        index: Long,
        shouldCancel: () -> Boolean,
        onFound: (DdsResult) -> Unit
    ) {
        FileInputStream(temp).channel.use { channel ->
            val length = channel.size()
            val buffer = ByteArray(CHUNK + 127)
            var position = 0L

            while (position + 128 <= length && !shouldCancel()) {
                val count = minOf(
                    buffer.size.toLong(),
                    length - position
                ).toInt()

                val bb = ByteBuffer.wrap(buffer, 0, count)
                var readPosition = position

                while (bb.hasRemaining()) {
                    val n = channel.read(bb, readPosition)
                    if (n <= 0) return
                    readPosition += n
                }

                for (i in 0 until count - 127) {
                    val result = parseDds(buffer, i) ?: continue

                    if (result.size <= length - (position + i)) {
                        onFound(
                            result.copy(
                                index = index,
                                offset = position + i,
                                compressed = true,
                                tempFile = temp
                            )
                        )
                    }
                }

                position += count - 127
            }
        }
    }

    fun extract(
        source: FileChannel,
        result: DdsResult,
        output: File
    ) {
        val input = if (result.compressed) {
            val temp = result.tempFile
                ?: throw Exception("File sementara DDS tidak ditemukan")

            FileInputStream(temp).channel
        } else {
            source
        }

        try {
            FileOutputStream(output).buffered().use { out ->
                val buffer = ByteArray(64 * 1024)
                var position = result.offset
                var remaining = result.size

                while (remaining > 0) {
                    val count = minOf(
                        buffer.size.toLong(),
                        remaining
                    ).toInt()

                    val bb = ByteBuffer.wrap(buffer, 0, count)
                    var readPosition = position

                    while (bb.hasRemaining()) {
                        val n = input.read(bb, readPosition)
                        if (n <= 0) {
                            throw Exception("Data DDS terpotong")
                        }
                        readPosition += n
                    }

                    out.write(buffer, 0, count)
                    position += count
                    remaining -= count
                }
            }
        } finally {
            if (result.compressed) input.close()
        }
    }

    private fun validZlib(a: Int, b: Int): Boolean {
        return ((a shl 8) + b) % 31 == 0 && (b and 32) == 0
    }

    private fun parseDds(
        data: ByteArray,
        position: Int
    ): DdsResult? {
        if (position < 0 || position + 128 > data.size) return null

        if (
            data[position] != 0x44.toByte() ||
            data[position + 1] != 0x44.toByte() ||
            data[position + 2] != 0x53.toByte() ||
            data[position + 3] != 0x20.toByte()
        ) return null

        val b = ByteBuffer.wrap(data, position, 128).slice()
            .order(ByteOrder.LITTLE_ENDIAN)

        if (b.getInt(4) != 124 || b.getInt(76) != 32) return null

        val height = b.getInt(12)
        val width = b.getInt(16)
        val mipmaps = b.getInt(28).coerceAtLeast(1)

        if (width !in 1..16384 || height !in 1..16384) return null

        val format = String(
            data,
            position + 84,
            4,
            Charsets.US_ASCII
        )

        val blockBytes = when (format) {
            "DXT1" -> 8L
            "DXT3", "DXT5" -> 16L
            else -> return null
        }

        var w = width
        var h = height
        var total = 128L

        repeat(mipmaps.coerceAtMost(16)) {
            total += ((w + 3) / 4).toLong() *
                ((h + 3) / 4) * blockBytes

            w = (w / 2).coerceAtLeast(1)
            h = (h / 2).coerceAtLeast(1)
        }

        return DdsResult(
            index = -1,
            offset = -1,
            width = width,
            height = height,
            format = format,
            mipmaps = mipmaps,
            size = total,
            compressed = false
        )
    }
}
