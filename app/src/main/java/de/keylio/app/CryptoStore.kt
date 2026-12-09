package de.keylio.app

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM encryption backed by a non-exportable Android Keystore key. */
class CryptoStore(private val directory: File) {
    private val alias = "keylio_local_vault_v1"
    private val key: SecretKey
        get() {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(alias, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(
                alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            return generator.generateKey()
        }

    private fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun decryptBytes(bytes: ByteArray): ByteArray {
        require(bytes.size > 12) { "Ungültige oder beschädigte Tresordatei" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size))
    }

    @Synchronized fun encryptText(text: String): String =
        Base64.encodeToString(encryptBytes(text.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    @Synchronized fun decryptText(value: String): String =
        decryptBytes(Base64.decode(value, Base64.NO_WRAP)).toString(Charsets.UTF_8)

    @Synchronized fun write(name: String, text: String) {
        if (!directory.exists() && !directory.mkdirs()) error("Tresorordner konnte nicht angelegt werden")
        val encrypted = encryptBytes(text.toByteArray(Charsets.UTF_8))
        val target = File(directory, name)
        val temporary = File(directory, "$name.tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(encrypted)
                stream.fd.sync()
            }
            if (target.exists() && !target.delete()) error("Alte Tresordatei konnte nicht ersetzt werden")
            if (!temporary.renameTo(target)) error("Tresordatei konnte nicht gespeichert werden")
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    @Synchronized fun read(name: String): String =
        decryptBytes(File(directory, name).readBytes()).toString(Charsets.UTF_8)

    @Synchronized fun delete(name: String) { File(directory, name).delete() }
}