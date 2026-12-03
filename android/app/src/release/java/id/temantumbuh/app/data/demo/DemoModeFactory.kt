package id.temantumbuh.app.data.demo

import android.content.Context

/**
 * Release build: demo mode is unavailable (ADR 0017). No local store, no write guard and therefore no code
 * path that simulates a payment, an entitlement or a booking.
 */
@Suppress("UNUSED_PARAMETER")
fun createDemoMode(context: Context): DemoMode = DemoMode.Disabled
