package com.renzo.without.capture;

import java.nio.charset.StandardCharsets;

/** Reads the cleartext SNI extension from a TLS ClientHello record, when present. */
final class TlsSniParser {
    private TlsSniParser() { }

    static String extractServerName(byte[] record) {
        if (record == null || record.length < 9 || (record[0] & 0xFF) != 0x16) return null;
        if ((record[1] & 0xFF) != 0x03) return null;

        int recordLength = u16(record, 3);
        if (recordLength <= 0 || recordLength > record.length - 5) return null;

        int p = 5;
        if (u8(record, p) != 0x01) return null; // ClientHello
        if (!has(record, p, 4, record.length)) return null;
        p += 4; // Handshake type + 24-bit length

        if (!has(record, p, 2 + 32 + 1, record.length)) return null;
        p += 2 + 32; // legacy_version + random

        int sessionLength = u8(record, p++);
        if (!has(record, p, sessionLength + 2, record.length)) return null;
        p += sessionLength;

        int cipherLength = u16(record, p);
        p += 2;
        if (!has(record, p, cipherLength + 1, record.length)) return null;
        p += cipherLength;

        int compressionLength = u8(record, p++);
        if (!has(record, p, compressionLength + 2, record.length)) return null;
        p += compressionLength;

        int extensionsLength = u16(record, p);
        p += 2;
        int extensionsEnd = Math.min(record.length, p + extensionsLength);
        if (extensionsEnd < p) return null;

        while (has(record, p, 4, extensionsEnd)) {
            int type = u16(record, p);
            int length = u16(record, p + 2);
            p += 4;
            if (!has(record, p, length, extensionsEnd)) return null;

            if (type == 0x0000 && length >= 5) { // server_name
                int listLength = u16(record, p);
                int q = p + 2;
                int listEnd = Math.min(p + length, q + listLength);
                while (has(record, q, 3, listEnd)) {
                    int nameType = u8(record, q++);
                    int nameLength = u16(record, q);
                    q += 2;
                    if (!has(record, q, nameLength, listEnd)) return null;
                    if (nameType == 0 && nameLength > 0) {
                        String host = new String(record, q, nameLength, StandardCharsets.US_ASCII);
                        if (host.length() <= 253 && host.indexOf(' ') < 0) return host;
                    }
                    q += nameLength;
                }
                return null;
            }
            p += length;
        }
        return null;
    }

    private static int u8(byte[] data, int offset) {
        return data[offset] & 0xFF;
    }

    private static int u16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static boolean has(byte[] data, int offset, int length, int limit) {
        return offset >= 0 && length >= 0 && offset <= limit && length <= limit - offset
                && limit <= data.length;
    }
}
