package com.pes2013.imgtool

import android.graphics.Bitmap
import java.io.File
import java.io.RandomAccessFile

object DdsPreviewDecoder {

    private fun u8(b: Byte) = b.toInt() and 255

    private fun u16(b: ByteArray, p: Int): Int =
        u8(b[p]) or (u8(b[p + 1]) shl 8)

    private fun u32(b: ByteArray, p: Int): Int =
        u8(b[p]) or (u8(b[p + 1]) shl 8) or
        (u8(b[p + 2]) shl 16) or (u8(b[p + 3]) shl 24)

    private fun rgb565(v: Int): Int {
        val r = (v shr 11) and 31
        val g = (v shr 5) and 63
        val b = v and 31
        return (255 shl 24) or
            (((r * 255 + 15) / 31) shl 16) or
            (((g * 255 + 31) / 63) shl 8) or
            ((b * 255 + 15) / 31)
    }

    private fun mix(a: Int, b: Int, wa: Int, wb: Int, div: Int): Int {
        val r = (((a shr 16 and 255) * wa +
            (b shr 16 and 255) * wb) / div)
        val g = (((a shr 8 and 255) * wa +
            (b shr 8 and 255) * wb) / div)
        val bl = (((a and 255) * wa + (b and 255) * wb) / div)
        return (255 shl 24) or (r shl 16) or (g shl 8) or bl
    }

    private fun colors(block: ByteArray, p: Int, dxt1: Boolean): IntArray {
        val c0 = rgb565(u16(block, p))
        val c1 = rgb565(u16(block, p + 2))

        return if (!dxt1 || u16(block, p) > u16(block, p + 2)) {
            intArrayOf(
                c0, c1,
                mix(c0, c1, 2, 1, 3),
                mix(c0, c1, 1, 2, 3)
            )
        } else {
            intArrayOf(
                c0, c1,
                mix(c0, c1, 1, 1, 2),
                0
            )
        }
    }

    fun decode(file: File): Bitmap {
        RandomAccessFile(file, "r").use { raf ->
            require(raf.length() >= 128) { "File DDS terlalu kecil" }

            val header = ByteArray(128)
            raf.readFully(header)

            require(String(header, 0, 4, Charsets.US_ASCII) == "DDS ") {
                "Header DDS tidak valid"
            }

            val height = u32(header, 12)
            val width = u32(header, 16)
            val fourCC = String(header, 84, 4, Charsets.US_ASCII)

            require(width in 1..8192 && height in 1..8192) {
                "Resolusi DDS tidak didukung"
            }

            require(fourCC == "DXT1" || fourCC == "DXT3" ||
                    fourCC == "DXT5") {
                "Format $fourCC belum didukung"
            }

            val isDxt1 = fourCC == "DXT1"
            val blockSize = if (isDxt1) 8 else 16
            val blocksX = (width + 3) / 4
            val blocksY = (height + 3) / 4
            val pixels = IntArray(width * height)
            val block = ByteArray(blockSize)

            for (by in 0 until blocksY) {
                for (bx in 0 until blocksX) {
                    raf.readFully(block)

                    val colorOffset = if (isDxt1) 0 else 8
                    val palette = colors(block, colorOffset, isDxt1)

                    var alphaValues = IntArray(16) { 255 }

                    if (fourCC == "DXT3") {
                        for (i in 0 until 8) {
                            val value = u8(block[i])
                            alphaValues[i * 2] = (value and 15) * 17
                            alphaValues[i * 2 + 1] = (value shr 4) * 17
                        }
                    }

                    if (fourCC == "DXT5") {
                        val a0 = u8(block[0])
                        val a1 = u8(block[1])
                        val ap = IntArray(8)
                        ap[0] = a0
                        ap[1] = a1

                        if (a0 > a1) {
                            for (i in 1..6) {
                                ap[i + 1] =
                                    ((7 - i) * a0 + i * a1) / 7
                            }
                        } else {
                            for (i in 1..4) {
                                ap[i + 1] =
                                    ((5 - i) * a0 + i * a1) / 5
                            }
                            ap[6] = 0
                            ap[7] = 255
                        }

                        var bits = 0L
                        for (i in 0 until 6) {
                            bits = bits or
                                (u8(block[i + 2]).toLong() shl (8 * i))
                        }

                        for (i in 0 until 16) {
                            val index = ((bits shr (3 * i)) and 7).toInt()
                            alphaValues[i] = ap[index]
                        }
                    }

                    val colorBits =
                        u32(block, colorOffset + 4).toLong() and 0xFFFFFFFFL

                    for (py in 0 until 4) {
                        for (px in 0 until 4) {
                            val local = py * 4 + px
                            val x = bx * 4 + px
                            val y = by * 4 + py

                            if (x >= width || y >= height) continue

                            val ci = ((colorBits shr (2 * local)) and 3).toInt()
                            val color = palette[ci]
                            val alpha = if (isDxt1 && ci == 3 &&
                                u16(block, 0) <= u16(block, 2)) {
                                0
                            } else {
                                alphaValues[local]
                            }

                            pixels[y * width + x] =
                                (color and 0x00FFFFFF) or (alpha shl 24)
                        }
                    }
                }
            }

            return Bitmap.createBitmap(
                pixels, width, height, Bitmap.Config.ARGB_8888
            )
        }
    }
}
