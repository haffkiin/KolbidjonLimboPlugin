package com.novisvet.limbo;

public class LimboPingCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("FAILED: " + msg);
        }
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAILED: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) throws Exception {
        // 1. VarInt encoding & decoding roundtrip
        int[] samples = {0, 1, 127, 128, 255, 767, 25666, 2097151};
        for (int v : samples) {
            byte[] encoded = ServerPinger.encodeVarInt(v);
            int decoded = ServerPinger.decodeVarInt(encoded);
            assertEquals(v, decoded, "VarInt roundtrip for " + v);
        }

        // 2. Handshake packet builds cleanly
        byte[] hs = ServerPinger.buildHandshakePacket("nsk1.joinserver.xyz", 25666, 770);
        assertTrue(hs.length > 10, "Handshake packet length > 10");

        // 3. Status JSON validation
        assertTrue(ServerPinger.isValidStatusJson("{\"version\":{\"name\":\"26.2\"},\"players\":{\"max\":20,\"online\":0}}"), "Valid MC status JSON");
        assertTrue(!ServerPinger.isValidStatusJson(""), "Empty string invalid");
        assertTrue(!ServerPinger.isValidStatusJson("not json"), "Garbage invalid");

        // 4. Auto-return state transitions
        assertTrue(KolbidjonLimboPlugin.shouldAutoReturn(true, false, true, 2, 2), "Waiting + online + confirmed + not staying -> return");
        assertTrue(!KolbidjonLimboPlugin.shouldAutoReturn(true, true, true, 2, 2), "Staying -> do not return");
        assertTrue(!KolbidjonLimboPlugin.shouldAutoReturn(true, false, true, 1, 2), "Only 1 check -> wait for confirmation");
        assertTrue(!KolbidjonLimboPlugin.shouldAutoReturn(false, false, true, 5, 2), "Not waiting (voluntary visitor) -> do not yank");
        assertTrue(!KolbidjonLimboPlugin.shouldAutoReturn(true, false, false, 0, 2), "Main offline -> do not return");

        // 5. Reverse heartbeat parsing
        assertEquals("OK", KolbidjonLimboPlugin.parseHeartbeatSignal("hb-ok-kolbidjon-hb-2026.hi4.qwertyx.host", "kolbidjon-hb-2026"), "OK heartbeat");
        assertEquals("DOWN", KolbidjonLimboPlugin.parseHeartbeatSignal("hb-down-kolbidjon-hb-2026.hi4.qwertyx.host", "kolbidjon-hb-2026"), "DOWN heartbeat");
        assertEquals("NONE", KolbidjonLimboPlugin.parseHeartbeatSignal("hi4.qwertyx.host", "kolbidjon-hb-2026"), "Normal ping -> NONE");
        assertEquals("NONE", KolbidjonLimboPlugin.parseHeartbeatSignal("hb-ok-wrongtoken.hi4.qwertyx.host", "kolbidjon-hb-2026"), "Wrong token -> NONE");

        // 6. Cross-server chat encode/decode
        String enc = KolbidjonLimboPlugin.encodeCrossChatHost("kolbidjon-hb-2026", "_kyrl1k_", "Заходи в Паркур!");
        assertTrue(enc.length() <= 255, "enc <= 255");
        String[] dec = KolbidjonLimboPlugin.decodeCrossChatHost(enc, "kolbidjon-hb-2026");
        assertTrue(dec != null && dec.length == 2, "dec pair");
        assertEquals("_kyrl1k_", dec[0], "dec sender");
        assertEquals("Заходи в Паркур!", dec[1], "dec msg");
        assertEquals(null, KolbidjonLimboPlugin.decodeCrossChatHost(enc, "bad"), "bad token -> null");

        // 7. Transfer back to survival on limbo shutdown/restart
        assertTrue(KolbidjonLimboPlugin.shouldTransferOnLimboShutdown(true, "ip152-89-199-107.joinserver.xyz", 25666), "Main online -> transfer on limbo shutdown");
        assertTrue(!KolbidjonLimboPlugin.shouldTransferOnLimboShutdown(false, "ip152-89-199-107.joinserver.xyz", 25666), "Main offline -> do not transfer on shutdown");
        assertTrue(!KolbidjonLimboPlugin.shouldTransferOnLimboShutdown(true, "", 25666), "Blank host -> do not transfer");

        // 8. Snowball damage in minigames (1.0 default, 0.5 snowman)
        assertEquals(1.0, KolbidjonLimboPlugin.computeSnowballDamage(0.0, false), "player snowball deals 1.0");
        assertEquals(0.5, KolbidjonLimboPlugin.computeSnowballDamage(0.0, true), "snowman snowball deals 0.5");
        assertEquals(3.0, KolbidjonLimboPlugin.computeSnowballDamage(3.0, false), "preserve higher vanilla damage");

        // 9. Return countdown default = 15s and pitch stays within Minecraft [0.5, 2.0] bounds
        assertEquals(15, KolbidjonLimboPlugin.DEFAULT_RETURN_COUNTDOWN_SECONDS, "Default return countdown must be 15 seconds");
        float pStart = KolbidjonLimboPlugin.computeCountdownPitch(15, 15);
        float pEnd = KolbidjonLimboPlugin.computeCountdownPitch(15, 1);
        assertTrue(pStart >= 0.99f && pStart <= 1.01f, "Start pitch ~1.0f");
        assertTrue(pEnd > pStart && pEnd <= 2.0f, "End pitch rises smoothly and stays <= 2.0f");

        System.out.println("LimboPingCheck: OK");
    }
}
