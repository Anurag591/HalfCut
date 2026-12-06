package com.wraxius.halfcut

import android.app.AlertDialog
import android.content.Context

/** Shows a rewarded video ad. Swap StubAds for an AdMob RewardedAd implementation. */
interface AdProvider {
    fun showRewarded(onRewarded: () -> Unit)
}

/** Handles the one-time "unlock Hard items forever" purchase. Swap StubBilling for Google Play Billing. */
interface BillingProvider {
    val priceLabel: String
    fun buyPremium(onPurchased: () -> Unit)
}

/** TEST ONLY: pretends to play an ad. */
class StubAds(private val ctx: Context) : AdProvider {
    override fun showRewarded(onRewarded: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle("Test rewarded ad")
            .setMessage("A real video ad would play here.\nWatch it fully to unlock 1 Hard item for one round.")
            .setPositiveButton("Finish ad") { _, _ -> onRewarded() }
            .setNegativeButton("Close early", null)
            .show()
    }
}

/** TEST ONLY: pretends to take a payment. */
class StubBilling(private val ctx: Context) : BillingProvider {
    override val priceLabel = "$1.99"
    override fun buyPremium(onPurchased: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle("Test purchase")
            .setMessage("Unlock all Hard items forever for $priceLabel?\n(No real payment is made.)")
            .setPositiveButton("Buy") { _, _ -> onPurchased() }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
