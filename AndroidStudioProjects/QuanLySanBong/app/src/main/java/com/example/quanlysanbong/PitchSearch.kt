package com.example.quanlysanbong

import java.text.Normalizer

object PitchSearch {
    private fun normalize(text: String) =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('đ', 'd')
            .trim().replace(Regex("\\s+"), " ")

    fun matches(pitch: SnPitch, query: String): Boolean {
        val key = normalize(query)
        if (key.isEmpty()) return true
        val type = Regex("""(?:san(?: bong)?\s*)?(5|7|11)(?:\s*nguoi)?""").matchEntire(key)
        if (type != null) return pitch.players == type.groupValues[1].toInt()
        return normalize(pitch.name).contains(key) || normalize(pitch.address).contains(key)
    }
}
