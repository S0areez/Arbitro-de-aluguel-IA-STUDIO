package com.example.data

data class PricingResult(
    val basePrice: Double,
    val distanceFee: Double,
    val urgencyFee: Double,
    val categoryMultiplier: Double,
    val subtotal: Double,
    val platformFee: Double,
    val netRefereeEarnings: Double
)

enum class MatchCategory(val defaultRate: Double, val displayName: String) {
    SOCIETY(80.0, "Futebol Society"),
    CAMPO(100.0, "Futebol de Campo"),
    FUTSAL(70.0, "Futsal"),
    ARENA(90.0, "Arena / Indoor")
}

class DynamicPricingService {

    /**
     * Calculates the dynamic price for a match considering distance, time urgency, category, and referee level take rate.
     * 
     * @param category The type of match (Society, Campo, Futsal, etc.)
     * @param distanceKm Estimated distance in kilometers between referee and match location
     * @param hoursUntilMatch Time remaining until match start (hours). If < 3 hours, urgency surge applies.
     * @param refereeLevel The tier of the referee ("Iniciante", "Intermediário", "Elite") which affects platform take rate.
     */
    fun calculateDynamicPrice(
        category: MatchCategory,
        distanceKm: Double,
        hoursUntilMatch: Double,
        refereeLevel: String = "Iniciante"
    ): PricingResult {
        val basePrice = category.defaultRate

        // Distance fee: R$ 2.50 per km beyond 5km
        val extraKm = maxOf(0.0, distanceKm - 5.0)
        val distanceFee = extraKm * 2.50

        // Urgency fee: Surcharge if match starts in less than 3 hours
        val urgencyFee = if (hoursUntilMatch < 3.0) {
            val urgencyFactor = (3.0 - hoursUntilMatch).coerceIn(0.0, 3.0)
            15.0 + (urgencyFactor * 10.0) // 15 to 45 BRL urgency bonus
        } else {
            0.0
        }

        // Category multiplier (e.g. Campo has higher physical demand)
        val categoryMultiplier = when (category) {
            MatchCategory.CAMPO -> 1.25
            MatchCategory.SOCIETY -> 1.0
            MatchCategory.FUTSAL -> 0.9
            MatchCategory.ARENA -> 1.15
        }

        val subtotal = ((basePrice + distanceFee + urgencyFee) * categoryMultiplier)

        // Take rate based on referee level (Iniciante = 40%, Intermediário = 25%, Elite = 10%)
        val takeRatePercentage = when (refereeLevel.lowercase()) {
            "elite" -> 0.10
            "intermediário", "intermediario" -> 0.25
            else -> 0.40
        }

        val platformFee = subtotal * takeRatePercentage
        val netRefereeEarnings = subtotal - platformFee

        return PricingResult(
            basePrice = basePrice,
            distanceFee = distanceFee,
            urgencyFee = urgencyFee,
            categoryMultiplier = categoryMultiplier,
            subtotal = subtotal,
            platformFee = platformFee,
            netRefereeEarnings = netRefereeEarnings
        )
    }
}
