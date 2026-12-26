package com.example.quanlysanbong

import org.junit.Assert.*
import org.junit.Test

class PitchSearchTest {
    private val pitch = SnPitch(1, "Sân bóng Cầu Đỏ", "Bình Thạnh", 320000, "4", 3.1, 0, 7)

    @Test fun partialNameAndAccents() {
        for (key in listOf("Cầu Đỏ", "  CAU   DO ", "đỏ", "binh thanh", " "))
            assertTrue(key, PitchSearch.matches(pitch, key))
    }

    @Test fun typeSearch() {
        for (size in listOf(5, 7, 11)) {
            val p = pitch.copy(players = size)
            for (key in listOf("$size", "Sân $size người", "${size} nguoi", "san $size"))
                assertTrue(key, PitchSearch.matches(p, key))
        }
    }

    @Test fun noResults() {
        assertFalse(PitchSearch.matches(pitch, "Sân 11 người"))
        assertFalse(PitchSearch.matches(pitch, "Gia Dinh"))
    }
}
