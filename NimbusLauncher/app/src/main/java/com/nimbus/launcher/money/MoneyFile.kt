package com.nimbus.launcher.money

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the encryption key lives: the Android Keystore in the app, plain memory in tests. */
interface KeySource {
    /** The log's key, or null when there is none. Throws when the key store can't answer right now. */
    fun find(): SecretKey?
    /** Makes the log's key. Replaces an existing one, so only call this when no log needs it. */
    fun create(): SecretKey
    /** True when the key store itself is fine, so a missing key really is missing. */
    fun works(): Boolean
    fun delete()
}

/** AES-256-GCM with a fresh IV each time. File: "TLMONEY", version, IV length, IV, ciphertext and tag. */
object Sealed {
    private val HEADER = "TLMONEY".toByteArray(Charsets.US_ASCII) + 1
    private const val CIPHER = "AES/GCM/NoPadding"

    class BadFormat : Exception()

    fun seal(key: SecretKey, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance(CIPHER)
        c.init(Cipher.ENCRYPT_MODE, key) // the key store picks a random IV
        val iv = c.iv
        c.updateAAD(HEADER)
        return HEADER + iv.size.toByte() + iv + c.doFinal(plain)
    }

    fun open(key: SecretKey, blob: ByteArray): ByteArray {
        val at = HEADER.size
        check(blob)
        val n = blob[at].toInt()
        val c = Cipher.getInstance(CIPHER)
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, at + 1, n))
        c.updateAAD(HEADER)
        return c.doFinal(blob, at + 1 + n, blob.size - at - 1 - n)
    }

    fun check(blob: ByteArray) {
        val at = HEADER.size
        if (blob.size <= at || !blob.copyOf(at).contentEquals(HEADER)) throw BadFormat()
        val n = blob[at].toInt()
        if (n !in 12..16 || blob.size < at + 1 + n + 16) throw BadFormat()
    }
}

/**
 * The log's one file. A file that can't be opened is never overwritten: either the key store is having
 * a moment (nothing is touched and the caller tries again later), or the file is moved aside and kept.
 * Not thread-safe: [MoneyStore] calls it from one thread.
 */
class MoneyFile(private val dir: File, private val keys: KeySource, private val pause: (Long) -> Unit = { Thread.sleep(it) }) {
    private val main = File(dir, "log.bin")
    private val temp = File(dir, "log.tmp")

    sealed class Loaded {
        /** [movedAside]: there was a log, it couldn't be opened, and it was kept under another name. */
        class Ready(val data: MoneyData, val movedAside: Boolean) : Loaded()
        /** Can't be opened right now. Nothing was changed; saving isn't allowed. */
        object Unavailable : Loaded()
    }

    private enum class Trouble { LATER, KEY_GONE, BROKEN }

    fun load(): Loaded {
        temp.delete() // a save that never finished; the real file is still whole
        if (!main.exists()) return Loaded.Ready(MoneyData(), false)
        var trouble = Trouble.LATER
        for (wait in WAITS) {
            if (wait > 0) pause(wait)
            trouble = try {
                val blob = main.readBytes()
                Sealed.check(blob)
                val key = keys.find()
                if (key != null) return Loaded.Ready(parse(Sealed.open(key, blob)), false)
                if (keys.works()) Trouble.KEY_GONE else Trouble.LATER
            } catch (e: Sealed.BadFormat) { Trouble.BROKEN
            } catch (e: Unreadable) { Trouble.BROKEN
            } catch (e: AEADBadTagException) { Trouble.BROKEN
            } catch (e: Exception) { Trouble.LATER }
            if (trouble == Trouble.BROKEN) break
        }
        if (trouble == Trouble.LATER) return Loaded.Unavailable
        return if (moveAside()) Loaded.Ready(MoneyData(), true) else Loaded.Unavailable
    }

    private class Unreadable(e: Exception) : Exception(e)

    private fun parse(plain: ByteArray): MoneyData = try { MoneyJson.read(String(plain, Charsets.UTF_8)) } catch (e: Exception) { throw Unreadable(e) }

    /** Keeps the file we can't open under another name. */
    fun moveAside(): Boolean {
        if (!main.exists()) return true
        return try {
            var n = 1
            while (File(dir, "set-aside-$n.bin").exists()) n++
            Files.move(main.toPath(), File(dir, "set-aside-$n.bin").toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (e: Exception) { false }
    }

    /** True once the new log is safely on disk. On false the old one is untouched. */
    fun save(d: MoneyData): Boolean {
        val plain = MoneyJson.write(d).toByteArray(Charsets.UTF_8)
        for (wait in WAITS) {
            if (wait > 0) pause(wait)
            try {
                // With a log on disk its key must exist: never make a new one over it just because the key store hiccuped
                val key = keys.find() ?: if (main.exists()) throw IllegalStateException("key missing") else keys.create()
                dir.mkdirs()
                FileOutputStream(temp).use { it.write(Sealed.seal(key, plain)); it.fd.sync() }
                Files.move(temp.toPath(), main.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                return true
            } catch (e: Exception) { temp.delete() }
        }
        return false
    }

    /** Deletes the log, anything moved aside, and the key. */
    fun deleteAll(): Boolean {
        val left = dir.listFiles()?.filterNot { it.delete() } ?: emptyList()
        if (left.isNotEmpty()) return false
        try { keys.delete() } catch (_: Exception) {}
        return true
    }

    private companion object { val WAITS = longArrayOf(0, 120, 400, 1000) }
}
