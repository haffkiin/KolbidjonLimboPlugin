package com.novisvet.limbo;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Минималистичный Minecraft Server List Ping (SLP) клиент для проверки готовности основного сервера.
 */
public final class ServerPinger {

    private ServerPinger() {}

    public static byte[] encodeVarInt(int value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(5);
        int v = value;
        while ((v & 0xFFFFFF80) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v & 0x7F);
        return out.toByteArray();
    }

    public static int decodeVarInt(byte[] data) {
        int numRead = 0;
        int result = 0;
        for (byte read : data) {
            int value = (read & 0x7F);
            result |= (value << (7 * numRead));
            numRead++;
            if (numRead > 5) {
                throw new IllegalArgumentException("VarInt too big");
            }
            if ((read & 0x80) == 0) {
                return result;
            }
        }
        throw new IllegalArgumentException("Incomplete VarInt");
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int numRead = 0;
        int result = 0;
        byte read;
        do {
            read = in.readByte();
            int value = (read & 0x7F);
            result |= (value << (7 * numRead));
            numRead++;
            if (numRead > 5) {
                throw new IOException("VarInt too big");
            }
        } while ((read & 0x80) != 0);
        return result;
    }

    public static byte[] buildHandshakePacket(String host, int port, int protocolVersion) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(encodeVarInt(0x00)); // Handshake packet ID
        body.write(encodeVarInt(protocolVersion));
        byte[] hostBytes = host.getBytes(StandardCharsets.UTF_8);
        body.write(encodeVarInt(hostBytes.length));
        body.write(hostBytes);
        body.write((port >>> 8) & 0xFF);
        body.write(port & 0xFF);
        body.write(encodeVarInt(1)); // Next state = Status

        byte[] payload = body.toByteArray();
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(encodeVarInt(payload.length));
        packet.write(payload);
        return packet.toByteArray();
    }

    public static boolean isValidStatusJson(String json) {
        if (json == null || json.isBlank()) return false;
        String t = json.trim();
        return t.startsWith("{") && t.endsWith("}") && (t.contains("\"version\"") || t.contains("\"players\""));
    }

    /**
     * Выполняет реальный Minecraft Status Ping: возвращает true только когда Paper полностью поднялся
     * и отвечает валидным JSON-статусом.
     */
    public static boolean isServerOnline(String host, int port, int timeoutMs) {
        if (host == null || host.isBlank() || port < 1 || port > 65535) {
            return false;
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            socket.setSoTimeout(timeoutMs);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());

            // 1. Handshake (state = 1 status)
            out.write(buildHandshakePacket(host, port, 770));
            // 2. Status Request (length=1, packetId=0x00)
            out.writeByte(0x01);
            out.writeByte(0x00);
            out.flush();

            // 3. Read Status Response
            int packetLength = readVarInt(in);
            if (packetLength <= 0 || packetLength > 1_048_576) {
                return false;
            }
            int packetId = readVarInt(in);
            if (packetId != 0x00) {
                return false;
            }
            int strLen = readVarInt(in);
            if (strLen <= 0 || strLen > 524_288) {
                return false;
            }
            byte[] jsonBytes = new byte[strLen];
            in.readFully(jsonBytes);
            String json = new String(jsonBytes, StandardCharsets.UTF_8);
            return isValidStatusJson(json);
        } catch (IOException ex) {
            return false;
        }
    }
}
