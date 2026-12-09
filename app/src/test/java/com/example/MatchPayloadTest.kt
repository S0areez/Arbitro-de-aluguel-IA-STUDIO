package com.example

import com.example.data.MatchEntity
import com.example.data.canonicalMatchModality
import com.example.data.supabase.SupabaseMatch
import com.example.data.supabase.WholeNumberAdapterFactory
import com.example.data.toSupabaseMatch
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regressão do erro 22P02 ao criar partida (preview AI Studio, 2026-12-09).
 *
 * O INSERT em `matches` falhava com Postgres 22P02 porque o app enviava
 * `"duration": 1.0` (Double) e `"modality": "Society 7"`. Reproduzido em
 * Postgres 16 local: 1.0 quebra coluna INTEGER com
 * `invalid input syntax for type integer: "1.0"`, e "Society 7" quebra
 * coluna ENUM. O payload do teste sandbox de 2026-12-08 usava
 * `"duration": 1` e `"modality": "Futebol"`.
 */
class MatchPayloadTest {

    private val moshi: Moshi = Moshi.Builder()
        .add(WholeNumberAdapterFactory())
        .addLast(KotlinJsonAdapterFactory()).build()

    private fun sampleMatch(modality: String = "Society 7", durationHours: Int = 1) =
        MatchEntity(
            contractorId = "22222222-2222-4222-8222-222222222222",
            contractorName = "Teste",
            refereeId = "",
            refereeName = "Aguardando Árbitro",
            date = "09/12/2026",
            time = "20:30",
            location = "Arena Teste",
            address = "Rua Teste, 100 - Sao Paulo",
            modality = modality,
            price = 115.0,
            status = "awaiting_payment",
            duration = durationHours
        )

    @Test
    fun durationIsSerializedAsIntegerNotFloat() {
        val json = moshi.adapter(SupabaseMatch::class.java).toJson(sampleMatch().toSupabaseMatch())
        // O valor que quebrava o INSERT era `"duration":1.0`.
        assertTrue("esperava \"duration\":1 no JSON, obteve: $json", json.contains("\"duration\":1"))
        assertFalse("JSON ainda contém duration 1.0: $json", json.contains("\"duration\":1.0"))
    }

    @Test
    fun durationReadsBackFromNumericAndInteger() {
        val fromNumeric = moshi.adapter(SupabaseMatch::class.java)
            .fromJson("{\"duration\":1.00}")!!
        val fromInteger = moshi.adapter(SupabaseMatch::class.java)
            .fromJson("{\"duration\":1}")!!
        assertEquals(1, fromNumeric.duration?.toInt())
        assertEquals(1, fromInteger.duration?.toInt())
    }

    @Test
    fun modalityIsNormalizedToBackendValues() {
        assertEquals("Society", canonicalMatchModality("Society 7"))
        assertEquals("Society", canonicalMatchModality("society"))
        assertEquals("Society", canonicalMatchModality("futebol_7"))
        assertEquals("Futebol", canonicalMatchModality("Campo"))
        assertEquals("Futebol", canonicalMatchModality("futebol"))
        assertEquals("Futebol", canonicalMatchModality("Futebol"))
        assertEquals("Futsal", canonicalMatchModality("Futsal"))
        assertEquals("Futsal", canonicalMatchModality("futsal"))
    }

    @Test
    fun payloadUsesNormalizedModalityAndDateWithTime() {
        val sm = sampleMatch(modality = "Society 7").toSupabaseMatch()
        assertEquals("Society", sm.modality)
        assertEquals("2026-12-09 20:30:00", sm.date)
        assertEquals("awaiting_payment", sm.status)
        assertEquals(null, sm.referee_id)
    }
}
