package com.patreek.drivedash.debug

/**
 * Filtro di sicurezza della sonda ELM: lascia passare SOLO comandi di lettura.
 * Tutto ciò che non è esplicitamente ammesso viene scartato prima di arrivare all'adattatore.
 *
 * Bloccati per costruzione (non in lista): sessione di programmazione (10 02 / 10 85),
 * security access (27), scritture (2E, 3B), reset (11), routine (31), download (34/36),
 * cancellazione errori (04, 14), communication control (28), e i comandi AT che cambiano
 * la velocità del bus o scrivono parametri permanenti nell'ELM (ATPB, ATPP, ATBRD...).
 *
 * Tiene traccia di ATCAF0/ATCAF1: con la formattazione automatica attiva il primo byte è il
 * servizio diagnostico; con ATCAF0 (frame grezzi, per TP2.0 VAG) il frame viene interpretato
 * come TP2.0.
 */
class ElmProbeGuard {

    /** true = ELM in ATCAF1 (default). */
    var autoFormatting = true
        private set

    /** Ultimo header impostato con ATSH (es. "7E1", "200"). */
    var header: String = ""
        private set

    /** Ritorna null se il comando è ammesso, altrimenti il motivo del rifiuto. */
    fun check(rawCommand: String): String? {
        val command = rawCommand.replace(" ", "").uppercase()
        if (command.isEmpty()) return "vuoto"
        return if (command.startsWith("AT")) checkAt(command) else checkPayload(command)
    }

    private fun checkAt(command: String): String? {
        val body = command.removePrefix("AT")
        // Protocolli ammessi: auto (0, già usato dall'app) e CAN 500 kbit 11/29 bit (6/7),
        // gli stessi del bus diagnostico del TT: niente rischio di bitrate sbagliato.
        if (body.startsWith("SP") || body.startsWith("TP")) {
            val p = body.drop(2).removePrefix("A")
            return if (p in setOf("0", "6", "7")) null else "protocollo $p non ammesso"
        }
        if (body == "CAF0") { autoFormatting = false; return null }
        if (body == "CAF1") { autoFormatting = true; return null }
        if (body.startsWith("SH") && body.length > 2) header = body.drop(2).trimStart('0')
        val ok = body in AT_EXACT || AT_WITH_ARGS.any { body.startsWith(it) && body.length > it.length }
        return if (ok) null else "AT$body non ammesso"
    }

    private fun checkPayload(command: String): String? {
        if (!command.all { it in HEX } || command.length % 2 != 0) return "non esadecimale"
        val bytes = command.chunked(2).map { it.toInt(16) }
        return if (autoFormatting) checkService(bytes) else checkTp20(bytes)
    }

    /** Payload con ATCAF1: byte 0 = servizio diagnostico (OBD/UDS/KWP). */
    private fun checkService(bytes: List<Int>): String? {
        val service = bytes[0]
        return when (service) {
            0x01, 0x09, 0x1A, 0x21, 0x22, 0x3E -> null
            0x10 -> if (bytes.getOrNull(1) in SAFE_SESSIONS) null else "sessione non ammessa"
            else -> "servizio %02X non ammesso".format(service)
        }
    }

    /** Frame grezzo con ATCAF0: protocollo di trasporto VAG TP2.0. */
    private fun checkTp20(bytes: List<Int>): String? {
        // Apertura canale verso 0x200: [centralina][C0][00][10][00][03][01]. Nient'altro.
        if (header == "200") {
            return if (bytes.size == 7 && bytes[1] == 0xC0) null else "su 0x200 solo apertura canale"
        }
        // Header OBD/ISO-TP (7DF, 7E0..7E7): frame singolo ISO-TP [lunghezza][servizio]...
        if (header == "7DF" || header.matches(Regex("7E[0-7]"))) {
            val length = bytes[0]
            if (length !in 1..7 || length > bytes.size - 1) return "solo frame ISO-TP singoli"
            return checkService(bytes.drop(1).take(length))
        }
        val op = bytes[0]
        return when {
            // Parametri canale, test, disconnessione, ACK: solo trasporto, nessun dato.
            op in 0xA0..0xAF || op in 0xB0..0xBF -> null
            // Dato in un solo frame: [op][len hi][len lo][servizio KWP][parametri...]
            op shr 4 in 0x0..0x3 -> {
                if (bytes.size < 4) return "frame TP2.0 troppo corto"
                val length = (bytes[1] shl 8) or bytes[2]
                if (length != bytes.size - 3) return "solo messaggi KWP in un frame"
                checkService(bytes.drop(3))
            }
            else -> "frame TP2.0 %02X non ammesso".format(op)
        }
    }

    private companion object {
        const val HEX = "0123456789ABCDEF"
        // 01 default, 03 extended (sola lettura estesa), 89 sessione standard VAG KWP.
        val SAFE_SESSIONS = setOf(0x01, 0x03, 0x89)
        // Comandi AT che toccano solo l'adattatore (eco, header, timeout, filtri in ricezione).
        val AT_EXACT = setOf(
            "Z", "WS", "D", "I", "E0", "E1", "L0", "L1", "H0", "H1", "S0", "S1", "DP", "DPN",
            "RV", "AR", "CRA", "CFC0", "CFC1", "R0", "R1", "AL", "NL", "V0", "V1", "CEA",
        )
        // ...gli stessi, con argomento (es. ATSH7E1, ATST64, ATCRA7E9, ATAT1, ATFCSD300000).
        val AT_WITH_ARGS = setOf("SH", "ST", "AT", "CRA", "CF", "CM", "FCSH", "FCSD", "FCSM", "CEA")
    }
}
