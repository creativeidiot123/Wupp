package com.wa.beastclient.core.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossSelfPairTest {

    private val ownPn = "15550001111@s.whatsapp.net"
    private val ownLid = "99887766@lid"

    @Test
    fun ownIdsPairWithEachOther() {
        assertFalse(WaRealtimeService.isCrossSelfPair(ownLid, ownPn, ownPn, ownLid))
        assertFalse(WaRealtimeService.isCrossSelfPair("99887766:5@lid", "15550001111:12@s.whatsapp.net", ownPn, ownLid))
    }

    @Test
    fun strangerNeverPairsWithOwnId() {
        assertTrue(WaRealtimeService.isCrossSelfPair("12345@lid", ownPn, ownPn, ownLid))
        assertTrue(WaRealtimeService.isCrossSelfPair(ownLid, "15559990000@s.whatsapp.net", ownPn, ownLid))
        // Our hidden id not known yet: still never give a stranger our number.
        assertTrue(WaRealtimeService.isCrossSelfPair("12345@lid", ownPn, ownPn, ""))
    }

    @Test
    fun strangersPairNormally() {
        assertFalse(WaRealtimeService.isCrossSelfPair("12345@lid", "15559990000@s.whatsapp.net", ownPn, ownLid))
        assertFalse(WaRealtimeService.isCrossSelfPair("12345@lid", "", ownPn, ownLid))
        assertFalse(WaRealtimeService.isCrossSelfPair("12345@lid", "15559990000@s.whatsapp.net", "", ""))
    }
}
