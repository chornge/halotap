package io.github.chornge.kmpeer.sample

/** The sample's whole sync contract, shared by all four apps. */
object Paths {
    const val SETTINGS = "/settings"
    const val SESSION = "/session"
    const val WORKOUT = "/workout"
}

enum class Units(val wire: String) { KM("km"), MI("mi") }

enum class Accent(val wire: String, val argb: Long) {
    BLUE(wire = "blue", argb = 0xFF3B82F6),
    GREEN(wire = "green", argb = 0xFF22C55E),
    PINK(wire = "pink", argb = 0xFFEC4899),
    AMBER(wire = "amber", argb = 0xFFF59E0B),
}

/** Set on the phone, used on the watch. */
data class SampleSettings(val units: Units = Units.KM, val accent: Accent = Accent.BLUE) {

    fun toPayload(): Map<String, Any?> = mapOf("units" to units.wire, "accent" to accent.wire)

    companion object {
        fun from(payload: Map<String, Any?>) = SampleSettings(
            units = Units.entries.firstOrNull { it.wire == payload["units"] } ?: Units.KM,
            accent = Accent.entries.firstOrNull { it.wire == payload["accent"] } ?: Accent.BLUE,
        )
    }
}

/** Signed in on the phone, handed to the watch. Absent means signed out. */
data class Session(val name: String, val token: String) {

    fun toPayload(): Map<String, Any?> = mapOf("name" to name, "token" to token)

    companion object {
        fun from(payload: Map<String, Any?>): Session? {
            val name = (payload["name"] as? String)?.takeIf { it.isNotBlank() } ?: return null
            val token = (payload["token"] as? String)?.takeIf { it.isNotBlank() } ?: return null
            return Session(name, token)
        }
    }
}

/** Finished on the watch, summarized on the phone. */
data class Workout(val minutes: Int, val kilometers: Double) {

    fun toPayload(): Map<String, Any?> = mapOf("minutes" to minutes, "kilometers" to kilometers)

    fun describe(units: Units): String {
        val distance = if (units == Units.MI) kilometers / KM_PER_MILE else kilometers
        val tenths = kotlin.math.round(distance * TENTHS).toLong()
        return "$minutes min · ${tenths / TENTHS}.${tenths % TENTHS} ${units.wire}"
    }

    companion object {
        private const val KM_PER_MILE = 1.609344
        private const val TENTHS = 10

        fun from(payload: Map<String, Any?>): Workout? {
            // Number, not Int: kmpeer delivers every integer as Long.
            val minutes = (payload["minutes"] as? Number)?.toInt() ?: return null
            val kilometers = (payload["kilometers"] as? Number)?.toDouble() ?: return null
            return Workout(minutes, kilometers)
        }
    }
}
