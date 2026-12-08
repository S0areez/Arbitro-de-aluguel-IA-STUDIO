package com.example.util

data class PricingBreakdown(
    val basePrice: Double,
    val timeSurcharge: Double,
    val timeLabel: String,
    val distanceCost: Double,
    val estimatedKm: Double,
    val surgeMultiplier: Double,
    val surgeLabel: String,
    val durationMultiplier: Double,
    val platformFee: Double,
    val refereeEarnings: Double,
    val totalSuggestedPrice: Double
)

object DynamicPricingCalculator {

    /**
     * Calculates the exact match price according to Apito MVP v1.0 Business Rules:
     * 1. Fixed Base Price by modality (Society = R$ 100, Campo = R$ 150, Futsal = R$ 100).
     * 2. Urgency Surcharge (< 12h = +30%).
     * 3. Distance Cost (Base 15 km included, > 15 km adds R$ 2.00 per extra km, multiplied by 1.4 urban correction factor).
     * 4. Platform Take-Rate (25% platform fee, 75% referee payout).
     */
    fun calculate(
        modality: String,
        time: String, // "HH:mm"
        estimatedKm: Double, // Calculated via PostGIS straight-line * 1.4 correction factor
        durationHours: Double,
        hoursUntilMatch: Double = 24.0, // Hours remaining until kickoff
        isWeekend: Boolean = false
    ): PricingBreakdown {
        // 1. Base price by modality
        val base = when {
            modality.contains("futsal", ignoreCase = true) -> 100.0
            modality.contains("campo", ignoreCase = true) || modality.contains("11", ignoreCase = true) -> 150.0
            modality.contains("society", ignoreCase = true) || modality.contains("7", ignoreCase = true) -> 100.0
            else -> 100.0
        }

        // 2. Urgency Surcharge ("Ágio do Desespero"): < 12h = +30%
        val (urgencyPercent, urgencyLabel) = when {
            hoursUntilMatch < 4.0 -> Pair(0.40, "Urgência Extrema (< 4h) (+40%)")
            hoursUntilMatch < 12.0 -> Pair(0.30, "Taxa de Urgência (< 12h) (+30%)")
            hoursUntilMatch < 24.0 -> Pair(0.15, "Planejamento Curto (+15%)")
            else -> Pair(0.00, "Antecipado (> 24h)")
        }
        val timeSurcharge = base * urgencyPercent

        // 3. Distance & Radius Rule: Standard 15 km included; > 15 km adds R$ 2.00 per extra km
        // Applied with 1.4 urban correction factor ("Voo do Pássaro")
        val correctedKm = estimatedKm * 1.4
        val extraKm = (correctedKm - 15.0).coerceAtLeast(0.0)
        val distanceCost = extraKm * 2.00

        // 4. Duration multiplier
        val durationMultiplier = when {
            durationHours >= 2.0 -> 1.8
            durationHours >= 1.5 -> 1.4
            else -> 1.0
        }

        // Subtotal & Total
        val subtotal = (base + timeSurcharge + distanceCost) * durationMultiplier
        val total = Math.round(subtotal).toDouble().coerceAtLeast(100.0)

        // 5. Margin Motor (AbacatePay Split): 25% platform take-rate, 75% referee earnings
        val platformFee = Math.round(total * 0.25 * 100.0) / 100.0
        val refereeEarnings = total - platformFee

        return PricingBreakdown(
            basePrice = base,
            timeSurcharge = timeSurcharge,
            timeLabel = urgencyLabel,
            distanceCost = distanceCost,
            estimatedKm = correctedKm,
            surgeMultiplier = if (urgencyPercent > 0) 1.0 + urgencyPercent else 1.0,
            surgeLabel = urgencyLabel,
            durationMultiplier = durationMultiplier,
            platformFee = platformFee,
            refereeEarnings = refereeEarnings,
            totalSuggestedPrice = total
        )
    }
}
