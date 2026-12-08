package com.example

import com.example.data.abacatepay.PaymentRetryPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentRetryPolicyTest {
    @Test
    fun firstAttemptAllowedOnlyWithoutExistingCharge() {
        assertTrue(PaymentRetryPolicy.canCreateBilling(null, null))
        assertTrue(PaymentRetryPolicy.canCreateBilling("", null))
        assertFalse(PaymentRetryPolicy.canCreateBilling("CREATING", null))
        assertFalse(PaymentRetryPolicy.canCreateBilling("RECONCILIATION_REQUIRED", null))
        assertFalse(PaymentRetryPolicy.canCreateBilling("PENDING", null))
        assertFalse(PaymentRetryPolicy.canCreateBilling("PAID", null))
        assertFalse(PaymentRetryPolicy.canCreateBilling(null, "pix_existing"))
    }

    @Test
    fun manualRetryOnlyAllowedAfterDefinitiveError() {
        assertTrue(PaymentRetryPolicy.canManuallyRetry("ERROR", null))
        assertTrue(PaymentRetryPolicy.canManuallyRetry("error", null))
        assertFalse(PaymentRetryPolicy.canManuallyRetry("CREATING", null))
        assertFalse(PaymentRetryPolicy.canManuallyRetry("RECONCILIATION_REQUIRED", null))
        assertFalse(PaymentRetryPolicy.canManuallyRetry("PENDING", null))
        assertFalse(PaymentRetryPolicy.canManuallyRetry("ERROR", "pix_existing"))
    }
}
