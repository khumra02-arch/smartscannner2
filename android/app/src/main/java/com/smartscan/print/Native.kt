package com.smartscan.print

/** Bridge to the shared C++/OpenCV engine (engine/src). */
object Native {
    const val MODE_AUTO = 0
    const val MODE_ORIGINAL = 1
    const val MODE_BW = 2
    const val MODE_SAVER = 3
    const val MODE_MAGIC = 4
    const val MODE_GRAY = 5

    init {
        System.loadLibrary("smartscan_jni")
    }

    /** Returns a page handle (0 when the data cannot be decoded). info = [recommended, applied, w, h]. */
    @JvmStatic external fun process(data: ByteArray, mode: Int, crop: Int, rotate: Int, info: IntArray): Long

    /** fmt: 0 = PNG, 1 = JPEG. maxSide 0 = full size. */
    @JvmStatic external fun encode(handle: Long, fmt: Int, quality: Int, maxSide: Int): ByteArray?

    @JvmStatic external fun free(handle: Long)

    @JvmStatic external fun buildPdf(
        handles: LongArray, paperW: Double, paperH: Double, margin: Double, quality: Int
    ): ByteArray?
}
