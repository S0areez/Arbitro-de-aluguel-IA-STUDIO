package com.example.data

data class PricingDetails(
    val category: String,
    val basePrice: Double,
    val distanceKm: Double,
    val distanceFee: Double,
    val hoursUntilMatch: Double,
    val urgencyFee: Double,
    val categoryMultiplier: Double,
    val finalPrice: Double,
    val platformTakeRate: Double,
    val refereeEarnings: Double
)

class PricingService {

    /**
     * Calculates dynamic pricing based on distance, time urgency, and match category
     * for the referee / goalkeeper marketplace model.
     */
    fun calculatePrice(
        category: String,
        distanceKm: Double,
        hoursUntilMatch: Double,
        refereeLevel: String = "Iniciante"
    ): PricingDetails {
        // 1. Base price by category
        val basePrice = when {
            category.contains("campo", ignoreCase = true) || category.contains("11", ignoreCase = true) -> 140.0
            category.contains("society", ignoreCase = true) || category.contains("7", ignoreCase = true) -> 110.0
            category.contains("futsal", ignoreCase = true) -> 90.0
            else -> 100.0
        }

        // 2. Distance cost: R$ 3.00 per km beyond 5km
        val extraKm = maxOf(0.0, distanceKm - 5.0)
        val distanceFee = extraKm * 3.00

        // 3. Urgency surcharge (Surge pricing for matches starting soon)
        // If match starts in less than 3 hours, add urgency bonus
        val urgencyFee = if (hoursUntilMatch < 3.0) {
            val factor = (3.0 - hoursUntilMatch).coerceIn(0.0, 3.0)
            20.0 + (factor * 15.0) // 20 to 65 BRL urgency surcharge
        } else {
            0.0
        }

        // 4. Category multiplier
        val categoryMultiplier = when {
            category.contains("campo", ignoreCase = true) -> 1.20
            category.contains("society", ignoreCase = true) -> 1.05
            else -> 1.0
        }

        val subtotal = (basePrice + distanceFee + urgencyFee) * categoryMultiplier

        // 5. Take rate based on referee level
        val takeRatePercent = when (refereeLevel.lowercase()) {
            "elite" -> 0.10
            "intermediário", "intermediario" -> 0.25
            else -> 0.40
        }

        val platformTakeRate = subtotal * takeRatePercent
        val refereeEarnings = subtotal - platformTakeRate

        return PricingDetails(
            category = category,
            basePrice = basePrice,
            distanceKm = distanceKm,
            distanceFee = distanceFee,
            hoursUntilMatch = hoursUntilMatch,
            urgencyFee = urgencyFee,
            categoryMultiplier = categoryMultiplier,
            finalPrice = subtotal,
            platformTakeRate = platformTakeRate,
            refereeEarnings = refereeEarnings
        )
    }
}
