package com.stardust.app.data.local.entity

/**
 * Maturity of a star. Persisted by name through [com.stardust.app.data.local.StardustConverters].
 *
 * RAW -> INCUBATING -> LANDED, with transitions allowed in either direction.
 */
enum class StarStatus {
    RAW,
    INCUBATING,
    LANDED,
}
