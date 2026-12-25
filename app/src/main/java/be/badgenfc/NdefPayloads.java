package be.badgenfc;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Constructions pures (testables hors Android) des contenus NDEF. */
public final class NdefPayloads {
    private NdefPayloads() {}

    public static String hex(byte[] b) {
        if (b == null) return "";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i++) {
            if (i > 0) s.append(':');
            s.append(String.format("%02X", b[i]));
        }
        return s.toString();
    }

    /** Payload d'un enregistrement texte NDEF (UTF-8, langue fr). */
    public static byte[] textPayload(String text) {
        byte[] lang = "fr".getBytes(StandardCharsets.US_ASCII);
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[1 + lang.length + body.length];
        out[0] = (byte) lang.length;
        System.arraycopy(lang, 0, out, 1, lang.length);
        System.arraycopy(body, 0, out, 1 + lang.length, body.length);
        return out;
    }

    /** Décode un payload texte NDEF, ou null si illisible. */
    public static String decodeText(byte[] p) {
        if (p == null || p.length == 0) return null;
        int langLen = p[0] & 0x3F;
        boolean utf16 = (p[0] & 0x80) != 0;
        if (1 + langLen > p.length) return null;
        return new String(p, 1 + langLen, p.length - 1 - langLen,
            utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
    }

    private static final String[] URI_PREFIX = {
        "", "http://www.", "https://www.", "http://", "https://",
        "tel:", "mailto:", "ftp://anonymous:anonymous@", "ftp://ftp.",
        "ftps://", "sftp://", "smb://", "nfs://", "ftp://", "dav://",
        "news:", "telnet://", "imap:", "rtsp://", "urn:", "pop:",
        "sip:", "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://",
        "tcpobex://", "irdaobex://", "file://", "urn:epc:id:",
        "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:",
        "urn:nfc:"};

    public static String decodeUri(byte[] p) {
        if (p == null || p.length == 0) return null;
        int code = p[0] & 0xFF;
        String prefix = code < URI_PREFIX.length ? URI_PREFIX[code] : "";
        return prefix + new String(p, 1, p.length - 1, StandardCharsets.UTF_8);
    }

    /** Normalise une URL saisie : ajoute https:// si aucun schéma. */
    public static String normalizeUrl(String url) {
        String u = url.trim();
        if (u.isEmpty()) return u;
        if (!u.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) u = "https://" + u;
        return u;
    }

    public static String vCard(String name, String phone, String email) {
        StringBuilder s = new StringBuilder("BEGIN:VCARD\r\nVERSION:3.0\r\n");
        if (!name.trim().isEmpty()) s.append("FN:").append(name.trim()).append("\r\n");
        if (!phone.trim().isEmpty()) s.append("TEL:").append(phone.trim()).append("\r\n");
        if (!email.trim().isEmpty()) s.append("EMAIL:").append(email.trim()).append("\r\n");
        return s.append("END:VCARD\r\n").toString();
    }

    /**
     * Payload Wi-Fi NDEF (application/vnd.wfa.wsc), format WPS :
     * Credential TLV avec SSID, type d'authentification, chiffrement, clé.
     * auth : 0x0001 ouvert, 0x0020 WPA2-PSK. Chiffrement : 0x0001 aucun, 0x0008 AES.
     */
    public static byte[] wifiPayload(String ssid, String password, boolean wpa2) {
        ByteArrayOutputStream cred = new ByteArrayOutputStream();
        tlv(cred, 0x1045, ssid.getBytes(StandardCharsets.UTF_8));            // SSID
        tlv(cred, 0x1003, new byte[]{0x00, (byte) (wpa2 ? 0x20 : 0x01)});   // Auth
        tlv(cred, 0x100F, new byte[]{0x00, (byte) (wpa2 ? 0x08 : 0x01)});   // Encryption
        if (wpa2) tlv(cred, 0x1027, password.getBytes(StandardCharsets.UTF_8)); // Network Key
        tlv(cred, 0x1020, new byte[6]);                                      // MAC (zéro)
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        tlv(out, 0x100E, cred.toByteArray());                                // Credential
        return out.toByteArray();
    }

    private static void tlv(ByteArrayOutputStream out, int type, byte[] value) {
        out.write((type >> 8) & 0xFF);
        out.write(type & 0xFF);
        out.write((value.length >> 8) & 0xFF);
        out.write(value.length & 0xFF);
        out.write(value, 0, value.length);
    }
}
