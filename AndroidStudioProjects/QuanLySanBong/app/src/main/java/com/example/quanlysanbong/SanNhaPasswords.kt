package com.example.quanlysanbong

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Salted password hashes; never return a stored password to the UI. */
object SanNhaPasswords {
    private const val iterations=210000
    fun valid(password: String) = password.length in 8..128 && password.any { it.isLetter() } && password.any { it.isDigit() }
    fun isHash(value: String) = value.startsWith("pbkdf2-sha256$")
    fun hash(password: String): String {
        val salt=ByteArray(16).also { SecureRandom().nextBytes(it) }
        val encoded=Base64.getEncoder()
        return "pbkdf2-sha256\$$iterations\$${encoded.encodeToString(salt)}\$${encoded.encodeToString(derive(password,salt,iterations))}"
    }
    fun verify(password: String, stored: String): Boolean {
        if(!isHash(stored)) return MessageDigest.isEqual(password.toByteArray(),stored.toByteArray())
        return try {
            val parts=stored.split('$')
            val count=parts[1].toInt()
            if(parts.size!=4 || count !in 10000..1000000) false else {
                val decoder=Base64.getDecoder()
                MessageDigest.isEqual(decoder.decode(parts[3]),derive(password,decoder.decode(parts[2]),count))
            }
        } catch(_: IllegalArgumentException) { false } catch(_: IndexOutOfBoundsException) { false }
    }
    private fun derive(password: String, salt: ByteArray, count: Int): ByteArray {
        val spec=PBEKeySpec(password.toCharArray(),salt,count,256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
}
