package app.pineapple.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A password-locked stream: AES-256-GCM in separately checked blocks, so any size works in little memory and
 * every block is verified before it is used. Block number and "last" flag are part of the check, so blocks
 * cannot be reordered, dropped or cut off unnoticed.
 */
object Vault {
    private val MAGIC = "PNAPPLE1".toByteArray()
    private const val BLOCK = 1 shl 20
    private const val ROUNDS = 310_000

    class WrongPassword : IOException("That password doesn't open this backup")

    private fun key(password: CharArray, salt: ByteArray): SecretKey =
        SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password, salt, ROUNDS, 256)).encoded, "AES")

    private fun cipher(mode: Int, key: SecretKey, number: Int, last: Boolean) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(8, number).array()))
        updateAAD(byteArrayOf(if (last) 1 else 0))
    }

    /** The key is new for every file, so counting blocks gives each one a unique nonce. */
    fun lock(out: OutputStream, password: CharArray): OutputStream {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val key = key(password, salt)
        val data = DataOutputStream(out).apply { write(MAGIC); write(salt) }
        return object : FilterOutputStream(out) {
            private val block = ByteArray(BLOCK)
            private var filled = 0
            private var number = 0
            private var closed = false
            private fun send(last: Boolean) {
                val sealed = cipher(Cipher.ENCRYPT_MODE, key, number++, last).doFinal(block, 0, filled)
                data.writeByte(if (last) 1 else 0); data.writeInt(sealed.size); data.write(sealed); filled = 0
            }
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                var at = off
                while (at < off + len) {
                    if (filled == BLOCK) send(false)
                    val n = minOf(BLOCK - filled, off + len - at)
                    b.copyInto(block, filled, at, at + n); filled += n; at += n
                }
            }
            override fun flush() = Unit
            override fun close() { if (closed) return; closed = true; send(true); data.flush(); data.close() }
        }
    }

    fun unlock(input: InputStream, password: CharArray): InputStream {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        val salt = ByteArray(16)
        try { data.readFully(magic); data.readFully(salt) } catch (_: java.io.EOFException) { throw IOException("This isn't a Pineapple backup") }
        if (!magic.contentEquals(MAGIC)) throw IOException("This isn't a Pineapple backup")
        val key = key(password, salt)
        return object : InputStream() {
            private var block = ByteArray(0)
            private var at = 0
            private var number = 0
            private var ended = false
            private fun more(): Boolean {
                while (at == block.size) {
                    if (ended) return false
                    try {
                        ended = data.readByte().toInt() == 1
                        val size = data.readInt()
                        if (size !in 16..BLOCK + 16) throw IOException("This backup is damaged")
                        val sealed = ByteArray(size).also(data::readFully)
                        block = cipher(Cipher.DECRYPT_MODE, key, number, ended).doFinal(sealed); at = 0; number++
                    } catch (_: AEADBadTagException) { throw if (number == 0) WrongPassword() else IOException("This backup is damaged") }
                    catch (_: java.io.EOFException) { throw IOException("This backup is incomplete") }
                }
                return true
            }
            override fun read(): Int = if (more()) block[at++].toInt() and 255 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                if (!more()) return -1
                val n = minOf(len, block.size - at)
                block.copyInto(b, off, at, at + n); at += n
                return n
            }
            override fun close() = data.close()
        }
    }
}
