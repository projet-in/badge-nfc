package be.badgenfc;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class NdefPayloadsTest {
    static int n = 0;
    static void ok(boolean c, String name) {
        n++;
        if (!c) throw new AssertionError("ÉCHEC: " + name);
        System.out.println("OK " + name);
    }

    public static void main(String[] args) {
        ok(NdefPayloads.hex(new byte[]{0x04, (byte) 0xA3, 0x00}).equals("04:A3:00"), "hex UID");
        ok(NdefPayloads.hex(new byte[0]).equals(""), "hex vide");

        byte[] t = NdefPayloads.textPayload("Bonjour é");
        ok(t[0] == 2 && t[1] == 'f' && t[2] == 'r', "texte en-tête fr");
        ok("Bonjour é".equals(NdefPayloads.decodeText(t)), "texte aller-retour UTF-8");
        ok(NdefPayloads.decodeText(new byte[]{0x05, 'f'}) == null, "texte tronqué rejeté");

        ok("https://www.exemple.be".equals(NdefPayloads.decodeUri(
            concat(new byte[]{0x02}, "exemple.be"))), "URI préfixe https://www.");
        ok("tel:0470123456".equals(NdefPayloads.decodeUri(
            concat(new byte[]{0x05}, "0470123456"))), "URI préfixe tel:");
        ok(NdefPayloads.normalizeUrl("exemple.be").equals("https://exemple.be"), "URL sans schéma");
        ok(NdefPayloads.normalizeUrl("tel:0470").equals("tel:0470"), "URL avec schéma inchangée");

        String v = NdefPayloads.vCard("David", "0470", "a@b.be");
        ok(v.contains("FN:David") && v.contains("TEL:0470") && v.contains("EMAIL:a@b.be")
            && v.startsWith("BEGIN:VCARD") && v.contains("END:VCARD"), "vCard complète");
        ok(!NdefPayloads.vCard("David", "", "").contains("TEL:"), "vCard champs vides omis");

        byte[] wifi = NdefPayloads.wifiPayload("MonWiFi", "secret123", true);
        ok(contains(wifi, "MonWiFi".getBytes(StandardCharsets.UTF_8)), "Wi-Fi SSID présent");
        ok(contains(wifi, "secret123".getBytes(StandardCharsets.UTF_8)), "Wi-Fi clé présente");
        ok(wifi[0] == 0x10 && wifi[1] == 0x0E, "Wi-Fi Credential TLV 0x100E");
        int declared = ((wifi[2] & 0xFF) << 8) | (wifi[3] & 0xFF);
        ok(declared == wifi.length - 4, "Wi-Fi longueur TLV cohérente");
        byte[] open = NdefPayloads.wifiPayload("Ouvert", "", false);
        ok(!contains(open, "secret".getBytes(StandardCharsets.UTF_8)), "Wi-Fi ouvert sans clé");

        ok(UpdateChecker.compareVersions("1.1.0", "1.0.0") > 0, "version plus récente");
        ok(UpdateChecker.compareVersions("1.0.0", "1.0.0") == 0, "version égale");
        UpdateChecker.Update u = UpdateChecker.parseRelease(
            "{\"tag_name\":\"v1.2.0\",\"assets\":[{\"browser_download_url\":"
            + "\"https://github.com/projet-in/badge-nfc/releases/download/v1.2.0/badge-nfc.apk\"}]}",
            "1.0.0");
        ok(u.newer && u.apkUrl.endsWith("badge-nfc.apk"), "release GitHub analysée");

        System.out.println(n + " tests OK");
    }

    static byte[] concat(byte[] a, String b) {
        byte[] bb = b.getBytes(StandardCharsets.UTF_8);
        byte[] out = Arrays.copyOf(a, a.length + bb.length);
        System.arraycopy(bb, 0, out, a.length, bb.length);
        return out;
    }

    static boolean contains(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++)
                if (hay[i + j] != needle[j]) continue outer;
            return true;
        }
        return false;
    }
}
