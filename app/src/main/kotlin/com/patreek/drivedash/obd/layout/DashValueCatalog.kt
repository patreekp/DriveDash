package com.patreek.drivedash.obd.layout

/**
 * Valori che l'editor può assegnare ai riquadri della dash: id del PID (obd_pids.json),
 * etichetta corta disegnata nella cornice e nome per l'elenco dell'editor (testi a schermo in
 * inglese). [NONE] lascia il riquadro vuoto, con la sola cornice.
 */
data class DashValue(val pidId: String, val label: String, val name: String)

object DashValueCatalog {

    const val NONE = "none"

    val values: List<DashValue> = listOf(
        DashValue("gear", "gear", "Gear"),
        DashValue("vehicle_speed", "speed", "Speed"),
        DashValue("engine_rpm", "rpm", "Engine RPM"),
        DashValue("engine_load", "en load", "Engine load"),
        DashValue("intake_pressure", "intake pr", "Intake pressure"),
        DashValue("barometric_pressure", "baro pr", "Barometric pressure"),
        DashValue("maf_rate", "MAF rate", "MAF rate"),
        DashValue("fuel_rail_pressure", "f rail pr", "Fuel rail pressure"),
        DashValue("fuel_pressure", "fuel pr", "Fuel pressure"),
        DashValue("fuel_level", "fuel level", "Fuel level"),
        DashValue("coolant_temp", "twater", "Coolant temp"),
        DashValue("oil_temp", "toil", "Oil temp"),
        DashValue("ambient_air_temp", "tambient", "Ambient temp"),
        DashValue(NONE, "", "Empty"),
    )

    fun find(pidId: String?): DashValue? = values.firstOrNull { it.pidId == pidId }

    /** Riquadri della dash che mostrano un dato OBD, con il valore predefinito di ognuno.
     * Data e ora (boxDate, boxTime) non sono qui: restano fisse. */
    val DEFAULT_BINDINGS: Map<String, String> = linkedMapOf(
        "boxFuelRail" to "fuel_rail_pressure",
        "boxIntake" to "intake_pressure",
        "boxGear" to "gear",
        "boxLoad" to "engine_load",
        "boxMaf" to "maf_rate",
        "boxSpeed" to "vehicle_speed",
        "boxRpm" to "engine_rpm",
        "boxTAmbient" to "ambient_air_temp",
        "boxTOil" to "oil_temp",
        "boxTWater" to "coolant_temp",
        "boxFuelPr" to "fuel_pressure",
        "boxFuelLevel" to "fuel_level",
    )
}
