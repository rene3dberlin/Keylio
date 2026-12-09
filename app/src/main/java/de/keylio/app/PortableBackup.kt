package de.keylio.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable backup encryption is password-derived and intentionally independent
 * from the Android Keystore so a backup can be restored on another phone.
 */
object PortableBackup {
    private val magic = byteArrayOf(0x4b, 0x4c, 0x59, 0x4f) // KLYO
    private const val VERSION = 1
    private const val ITERATIONS = 240_000

    fun export(vault: VaultDatabase, password: CharArray, output: OutputStream) {
        require(password.size >= 8) { "Das Backup-Passwort muss mindestens 8 Zeichen haben." }
        val payloadBytes = ByteArrayOutputStream()
        DataOutputStream(payloadBytes).use { data ->
            val entries = vault.list()
            data.writeInt(entries.size)
            entries.forEach { entry ->
                data.writeUTF(entry.title)
                data.writeUTF(entry.category)
                data.writeBoolean(entry.pinned)
                val body = vault.text(entry).toByteArray(Charsets.UTF_8)
                data.writeInt(body.size)
                data.write(body)
            }
        }

        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(magic + byteArrayOf(0, 0, 0, VERSION.toByte()))
        val encrypted = cipher.doFinal(payloadBytes.toByteArray())

        DataOutputStream(output).use { data ->
            data.write(magic)
            data.writeInt(VERSION)
            data.write(salt)
            data.write(iv)
            data.writeInt(encrypted.size)
            data.write(encrypted)
            data.flush()
        }
        password.fill('\u0000')
    }

    fun import(input: InputStream, vault: VaultDatabase, password: CharArray): Int {
        require(password.size >= 8) { "Bitte das Backup-Passwort eingeben." }
        try {
            val encodedFile = input.readBytes()
            val raw = DataInputStream(ByteArrayInputStream(encodedFile)).use { data ->
                val foundMagic = ByteArray(4).also(data::readFully)
                require(foundMagic.contentEquals(magic)) { "Das ist keine Keylio-Backup-Datei." }
                val version = data.readInt()
                require(version == VERSION) { "Diese Backup-Version wird nicht unterstützt." }
                val salt = ByteArray(16).also(data::readFully)
                val iv = ByteArray(12).also(data::readFully)
                val length = data.readInt()
                require(length >= 16 && length <= data.available()) { "Die Backup-Datei ist beschädigt." }
                val encrypted = ByteArray(length).also(data::readFully)
                require(data.read() == -1) { "Die Backup-Datei enthält ungültige Zusatzdaten." }
                Triple(salt, iv, encrypted)
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, raw.first), GCMParameterSpec(128, raw.second))
            cipher.updateAAD(magic + byteArrayOf(0, 0, 0, VERSION.toByte()))
            val plain = try { cipher.doFinal(raw.third) } catch (_: Exception) {
                throw IllegalArgumentException("Falsches Passwort oder beschädigte Backup-Datei.")
            }
            var restored = 0
            DataInputStream(ByteArrayInputStream(plain)).use { data ->
                val count = data.readInt()
                require(count >= 0 && count <= data.available() / 9) { "Ungültige Anzahl an Einträgen im Backup." }
                repeat(count) {
                    val title = data.readUTF()
                    val category = data.readUTF()
                    val pinned = data.readBoolean()
                    val size = data.readInt()
                    require(size >= 0 && size <= data.available()) { "Ein Text im Backup ist beschädigt." }
                    val body = ByteArray(size).also(data::readFully).toString(Charsets.UTF_8)
                    val id = vault.save(title, category, body)
                    if (pinned) vault.setPinned(Entry(id, title, category, false, System.currentTimeMillis(), ""), true)
                    restored++
                }
                require(data.read() == -1) { "Das Backup enthält ungültige Daten." }
            }
            return restored
        } finally {
            password.fill('\u0000')
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}