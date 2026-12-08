package com.example.data.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/**
 * Endereço gratuito, sem Google e sem chave paga.
 *
 * Busca de endereço: Nominatim (OpenStreetMap), sem chave de API.
 * Regras do uso gratuito do Nominatim que este código respeita:
 * - no máximo 1 requisição por segundo (throttle interno);
 * - User-Agent identificando o app, como exige a política de uso;
 * - sem geocodificação em massa — só a busca digitada pelo usuário,
 *   com debounce na tela e no máximo 5 sugestões por busca.
 * Se a busca falhar ou não trouxer sugestão, o endereço digitado vale
 * como texto e latitude/longitude ficam nulas — nada trava a criação.
 *
 * Mapa: nenhum SDK de mapa embutido e nenhuma chave. O local abre no
 * mapa externo do aparelho pelo link do OpenStreetMap (ou pelo app de
 * mapas, via geo:), com as coordenadas quando existirem.
 */
data class AddressSuggestion(
    val displayName: String,
    val address: String,
    val latitude: Double,
    val longitude: Double
)

object FreeAddressSearch {
    private const val NOMINATIM_URL = "https://nominatim.openstreetmap.org/search"
    private const val USER_AGENT = "Apito/1.0 (https://github.com/S0areez/Arbitro-de-aluguel-IA-STUDIO)"
    private const val MIN_INTERVAL_MS = 1_100L

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var lastRequestAt = 0L

    private val cache = LinkedHashMap<String, List<AddressSuggestion>>()

    suspend fun search(query: String): List<AddressSuggestion> {
        val q = query.trim()
        if (q.length < 3) return emptyList()
        cache[q]?.let { return it }
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val wait = MIN_INTERVAL_MS - (now - lastRequestAt)
            if (wait > 0) Thread.sleep(wait)
            lastRequestAt = System.currentTimeMillis()
            try {
                val url = "$NOMINATIM_URL?format=jsonv2&addressdetails=1&limit=5" +
                    "&countrycodes=br&viewbox=-46.9,-24.0,-46.3,-23.4&bounded=1" +
                    "&q=${Uri.encode(q)}"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext emptyList()
                    val body = response.body?.string().orEmpty()
                    val parsed = parse(body)
                    if (cache.size > 50) cache.clear()
                    cache[q] = parsed
                    parsed
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    internal fun parse(json: String): List<AddressSuggestion> {
        val out = mutableListOf<AddressSuggestion>()
        val arr = try {
            JSONArray(json)
        } catch (_: Exception) {
            return out
        }
        for (i in 0 until minOf(arr.length(), 5)) {
            val obj = arr.optJSONObject(i) ?: continue
            val lat = obj.optDouble("lat", Double.NaN)
            val lon = obj.optDouble("lon", Double.NaN)
            if (!lat.isFinite() || !lon.isFinite()) continue
            val display = obj.optString("display_name").ifBlank { continue }
            val addr = obj.optJSONObject("address")
            val road = addr?.optString("road").orEmpty()
            val number = addr?.optString("house_number").orEmpty()
            val suburb = addr?.optString("suburb").orEmpty()
            val city = addr?.optString("city").orEmpty()
                .ifBlank { addr?.optString("town").orEmpty() }
                .ifBlank { addr?.optString("municipality").orEmpty() }
            val short = listOf(
                listOf(road, number).filter { it.isNotBlank() }.joinToString(" "),
                suburb, city
            ).filter { it.isNotBlank() }.joinToString(", ").ifBlank { display }
            out.add(AddressSuggestion(displayName = display, address = short, latitude = lat, longitude = lon))
        }
        return out
    }

    /** Abre o local no mapa externo, sem chave e sem SDK. */
    fun openInMaps(context: Context, latitude: Double?, longitude: Double?, address: String, locationName: String) {
        val uri = if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            Uri.parse("https://www.openstreetmap.org/?mlat=$latitude&mlon=$longitude#map=16/$latitude/$longitude")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode("$locationName, $address")}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
