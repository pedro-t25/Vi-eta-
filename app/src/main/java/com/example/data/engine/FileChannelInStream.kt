package com.example.data.engine

import android.os.ParcelFileDescriptor
import net.sf.sevenzipjbinding.IInStream
import net.sf.sevenzipjbinding.ISeekableStream
import net.sf.sevenzipjbinding.SevenZipException
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Seekable 7-Zip-JBinding input stream backed directly by a ParcelFileDescriptor's FileChannel.
 * Reads archives directly through the file descriptor without copying the whole file to cache.
 */
class FileChannelInStream(
    private val pfd: ParcelFileDescriptor
) : IInStream {

    private val fileInputStream = FileInputStream(pfd.fileDescriptor)
    private val channel: FileChannel = fileInputStream.channel

    override fun read(data: ByteArray): Int {
        if (data.isEmpty()) return 0
        return try {
            val bytesRead = channel.read(ByteBuffer.wrap(data))
            // 7-Zip-JBinding contract: 0 signals end-of-stream (not -1)
            if (bytesRead == -1) 0 else bytesRead
        } catch (e: IOException) {
            throw SevenZipException("Failed reading from file descriptor", e)
        }
    }

    override fun seek(offset: Long, seekOrigin: Int): Long {
        return try {
            val target = when (seekOrigin) {
                ISeekableStream.SEEK_SET -> offset
                ISeekableStream.SEEK_CUR -> channel.position() + offset
                ISeekableStream.SEEK_END -> channel.size() + offset
                else -> throw SevenZipException("Unsupported seek origin: $seekOrigin")
            }.coerceAtLeast(0L)
            channel.position(target)
            target
        } catch (e: IOException) {
            throw SevenZipException("Failed seeking file descriptor", e)
        }
    }

    override fun close() {
        try {
            fileInputStream.close()
        } catch (_: Exception) {
        }
        try {
            pfd.close()
        } catch (_: Exception) {
        }
    }
}
