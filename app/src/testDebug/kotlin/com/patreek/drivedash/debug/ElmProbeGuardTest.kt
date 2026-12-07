package com.patreek.drivedash.debug

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ElmProbeGuardTest {

    private fun allowed(vararg commands: String) {
        val guard = ElmProbeGuard()
        commands.dropLast(1).forEach { guard.check(it) }
        assertNull(commands.last(), guard.check(commands.last()))
    }

    private fun blocked(vararg commands: String) {
        val guard = ElmProbeGuard()
        commands.dropLast(1).forEach { guard.check(it) }
        assertNotNull(commands.last(), guard.check(commands.last()))
    }

    @Test fun letture_ammesse() {
        allowed("0100"); allowed("01 0C"); allowed("0902"); allowed("22F190"); allowed("2101")
        allowed("1003"); allowed("1089"); allowed("3E00")
    }

    @Test fun servizi_pericolosi_bloccati() {
        blocked("1002"); blocked("1085"); blocked("2701"); blocked("2E F1 90 00")
        blocked("1101"); blocked("3101FF00"); blocked("3401"); blocked("04"); blocked("14FFFFFF")
        blocked("2803"); blocked("3B01")
    }

    @Test fun at_ammessi_e_bloccati() {
        allowed("ATZ"); allowed("ATSP6"); allowed("ATSH7E1"); allowed("ATST64"); allowed("ATCRA7E9")
        allowed("ATH1"); allowed("ATCAF0")
        blocked("ATSP8"); blocked("ATSPB"); blocked("ATPB C0 01"); blocked("ATPP 2C SV 81")
        blocked("ATBRD 08"); blocked("ATMA"); blocked("ATSH")
    }

    @Test fun tp20_solo_apertura_canale_e_kwp_di_lettura() {
        allowed("ATCAF0", "ATSH200", "02 C0 00 10 00 03 01")
        blocked("ATCAF0", "ATSH200", "02 C0 00 10")
        allowed("ATCAF0", "ATSH740", "A0 0F 8A FF 32 FF")
        allowed("ATCAF0", "ATSH740", "10 00 02 10 89")
        allowed("ATCAF0", "ATSH740", "11 00 02 21 01")
        blocked("ATCAF0", "ATSH740", "10 00 02 10 85")
        blocked("ATCAF0", "ATSH740", "10 00 02 27 01")
        blocked("ATCAF0", "ATSH740", "10 00 05 21 01")
    }

    @Test fun isotp_grezzo_solo_letture() {
        allowed("ATCAF0", "ATSH7DF", "02 01 00 00 00 00 00 00")
        allowed("ATCAF0", "ATSH7E1", "03 22 F1 87")
        blocked("ATCAF0", "ATSH7E1", "02 10 02")
        blocked("ATCAF0", "ATSH7E1", "02 27 01")
        blocked("ATCAF0", "ATSH7E1", "09 22 F1 87")
    }
}
