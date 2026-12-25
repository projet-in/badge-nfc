package be.badgenfc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.IsoDep;
import android.nfc.tech.MifareClassic;
import android.nfc.tech.MifareUltralight;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;
import android.nfc.tech.NfcA;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Badge NFC — outil légitime : lire ses propres cartes/tags 13,56 MHz,
 * écrire texte/URL/Wi-Fi/contact sur tags vierges, copier le contenu NDEF
 * non protégé d'un tag vers un tag vierge.
 * Aucune fonction de contournement de mot de passe, aucune tentative de clé,
 * aucun clonage de badge protégé : une carte protégée est signalée comme
 * telle et laissée intacte.
 */
public class MainActivity extends Activity implements NfcAdapter.ReaderCallback {
    private NfcAdapter adapter;
    private TextView status, result, historyView;
    private EditText field1, field2, field3;
    private Spinner modeSpinner;
    private CheckBox lockCheck;
    private NdefMessage pendingWrite;   // écriture armée, en attente d'un tag
    private String pendingLabel;
    private NdefMessage lastReadNdef;   // pour la copie
    private String lastReadUid;

    private static final String[] MODES = {
        "Texte", "URL / lien", "Wi-Fi (SSID + mot de passe)",
        "Contact (nom / tél. / e-mail)", "Copier le dernier contenu lu"};

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        adapter = NfcAdapter.getDefaultAdapter(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 40, 40, 40);

        TextView title = new TextView(this);
        title.setText("Badge NFC");
        title.setTextSize(26);
        root.addView(title);

        TextView warn = new TextView(this);
        warn.setText("⚠️ N'utilise cette app que sur tes propres cartes/tags, ou avec "
            + "l'autorisation du propriétaire. Une carte protégée par mot de passe/clé "
            + "ne peut pas être copiée ni modifiée ici, et l'app n'essaie aucune clé. "
            + "NFC téléphone = 13,56 MHz : les badges de porte 125 kHz sont incompatibles.");
        warn.setTextColor(Color.rgb(180, 60, 0));
        root.addView(warn);

        status = new TextView(this);
        status.setTextSize(16);
        root.addView(status);

        result = new TextView(this);
        result.setText("Approche une carte ou un tag du dos du téléphone pour le lire.");
        root.addView(result);

        TextView writeTitle = new TextView(this);
        writeTitle.setText("\nÉcrire sur un tag vierge");
        writeTitle.setTextSize(20);
        root.addView(writeTitle);

        modeSpinner = new Spinner(this);
        modeSpinner.setAdapter(new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item, MODES));
        root.addView(modeSpinner);

        field1 = field(root, "Texte / URL / SSID Wi-Fi / nom du contact");
        field2 = field(root, "Mot de passe Wi-Fi / téléphone (si besoin)");
        field3 = field(root, "E-mail du contact (si besoin)");

        lockCheck = new CheckBox(this);
        lockCheck.setText("Verrouiller en lecture seule après écriture (IRRÉVERSIBLE)");
        root.addView(lockCheck);

        Button writeBtn = new Button(this);
        writeBtn.setText("Préparer l'écriture, puis approcher le tag vierge");
        writeBtn.setOnClickListener(v -> armWrite());
        root.addView(writeBtn);

        Button cancelBtn = new Button(this);
        cancelBtn.setText("Annuler l'écriture en attente");
        cancelBtn.setOnClickListener(v -> {
            pendingWrite = null;
            toast("Écriture annulée. Mode lecture.");
            refreshStatus();
        });
        root.addView(cancelBtn);

        Button updateBtn = new Button(this);
        updateBtn.setText("Vérifier les mises à jour (v" + UpdateChecker.VERSION + ")");
        updateBtn.setOnClickListener(v -> checkUpdate());
        root.addView(updateBtn);

        TextView histTitle = new TextView(this);
        histTitle.setText("\nHistorique local");
        histTitle.setTextSize(20);
        root.addView(histTitle);
        historyView = new TextView(this);
        root.addView(historyView);
        Button clearBtn = new Button(this);
        clearBtn.setText("Effacer l'historique");
        clearBtn.setOnClickListener(v -> {
            prefs().edit().remove("history").apply();
            refreshHistory();
        });
        root.addView(clearBtn);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        refreshHistory();
    }

    private EditText field(LinearLayout root, String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        root.addView(e);
        return e;
    }

    @Override protected void onResume() {
        super.onResume();
        if (adapter == null) {
            status.setText("❌ Ce téléphone n'a pas de NFC.");
        } else if (!adapter.isEnabled()) {
            status.setText("❌ NFC désactivé : active-le dans les réglages Android.");
        } else {
            adapter.enableReaderMode(this, this,
                NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                    | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V
                    | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                null);
            refreshStatus();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (adapter != null) adapter.disableReaderMode(this);
    }

    private void refreshStatus() {
        status.setText(pendingWrite != null
            ? "✍️ Écriture armée (" + pendingLabel + ") : approche le tag vierge."
            : "📖 Mode lecture : approche une carte/tag.");
    }

    // ---------- Lecture / écriture sur tag découvert ----------

    @Override public void onTagDiscovered(Tag tag) {
        runOnUiThread(() -> {
            try {
                if (pendingWrite != null) writeToTag(tag);
                else readTag(tag);
            } catch (Exception e) {
                result.setText("Erreur : " + e.getMessage());
            }
            refreshStatus();
        });
    }

    private void readTag(Tag tag) throws Exception {
        String uid = NdefPayloads.hex(tag.getId());
        lastReadUid = uid;
        StringBuilder s = new StringBuilder();
        s.append("UID : ").append(uid.isEmpty() ? "(aléatoire/absent)" : uid).append('\n');
        s.append("Technologies : ");
        List<String> techs = new ArrayList<>();
        for (String t : tag.getTechList()) techs.add(t.substring(t.lastIndexOf('.') + 1));
        s.append(String.join(", ", techs)).append('\n');

        NfcA a = NfcA.get(tag);
        if (a != null) s.append(String.format(Locale.FRANCE,
            "ATQA : %02X %02X · SAK : %02X\n", a.getAtqa()[0], a.getAtqa()[1], a.getSak()));

        MifareClassic mc = MifareClassic.get(tag);
        if (mc != null) s.append("MIFARE Classic ").append(mc.getSize() / 1024)
            .append(" Ko, ").append(mc.getSectorCount())
            .append(" secteurs — contenu protégé par clés : non lu, aucune clé essayée.\n");
        MifareUltralight mu = MifareUltralight.get(tag);
        if (mu != null) s.append("MIFARE Ultralight type ").append(mu.getType()).append('\n');
        if (IsoDep.get(tag) != null)
            s.append("ISO-DEP (carte à puce / badge sécurisé) : contenu non accessible sans les clés du propriétaire.\n");

        Ndef ndef = Ndef.get(tag);
        lastReadNdef = null;
        if (ndef != null) {
            ndef.connect();
            s.append("NDEF : ").append(ndef.getType())
                .append(", capacité ").append(ndef.getMaxSize()).append(" octets, ")
                .append(ndef.isWritable() ? "inscriptible" : "lecture seule (verrouillé)")
                .append(ndef.canMakeReadOnly() ? ", verrouillable" : "").append('\n');
            NdefMessage msg = ndef.getNdefMessage();
            if (msg == null) {
                s.append("Contenu NDEF : vide.\n");
            } else {
                lastReadNdef = msg;
                s.append("Contenu NDEF (copiable vers un tag vierge) :\n");
                for (NdefRecord r : msg.getRecords()) s.append(" • ").append(describe(r)).append('\n');
            }
            ndef.close();
        } else if (NdefFormatable.get(tag) != null) {
            s.append("Tag vierge formatable en NDEF : prêt pour une écriture.\n");
        } else {
            s.append("Pas de NDEF : badge/carte non programmable par cette app.\n");
        }
        result.setText(s.toString());
        addHistory("Lecture " + uid + " (" + String.join(",", techs) + ")"
            + (lastReadNdef != null ? " + contenu NDEF" : ""));
    }

    private String describe(NdefRecord r) {
        short tnf = r.getTnf();
        String type = new String(r.getType(), StandardCharsets.US_ASCII);
        byte[] p = r.getPayload();
        if (tnf == NdefRecord.TNF_WELL_KNOWN && "T".equals(type)) {
            String t = NdefPayloads.decodeText(p);
            return "Texte : " + (t == null ? "(illisible)" : t);
        }
        if (tnf == NdefRecord.TNF_WELL_KNOWN && "U".equals(type)) {
            String u = NdefPayloads.decodeUri(p);
            return "URL : " + (u == null ? "(illisible)" : u);
        }
        if (tnf == NdefRecord.TNF_MIME_MEDIA)
            return "MIME " + type + " (" + p.length + " octets)";
        return "Type " + type + " TNF " + tnf + " (" + p.length + " octets)";
    }

    private void armWrite() {
        int mode = modeSpinner.getSelectedItemPosition();
        String f1 = field1.getText().toString().trim();
        String f2 = field2.getText().toString();
        String f3 = field3.getText().toString().trim();
        NdefMessage msg;
        String label;
        try {
            switch (mode) {
                case 0:
                    if (f1.isEmpty()) { toast("Écris d'abord le texte."); return; }
                    msg = new NdefMessage(new NdefRecord(NdefRecord.TNF_WELL_KNOWN,
                        NdefRecord.RTD_TEXT, new byte[0], NdefPayloads.textPayload(f1)));
                    label = "texte"; break;
                case 1:
                    if (f1.isEmpty()) { toast("Écris d'abord l'URL."); return; }
                    msg = new NdefMessage(NdefRecord.createUri(NdefPayloads.normalizeUrl(f1)));
                    label = "URL"; break;
                case 2:
                    if (f1.isEmpty()) { toast("Écris d'abord le nom du Wi-Fi (SSID)."); return; }
                    boolean wpa2 = !f2.isEmpty();
                    msg = new NdefMessage(new NdefRecord(NdefRecord.TNF_MIME_MEDIA,
                        "application/vnd.wfa.wsc".getBytes(StandardCharsets.US_ASCII),
                        new byte[0], NdefPayloads.wifiPayload(f1, f2, wpa2)));
                    label = "Wi-Fi " + f1; break;
                case 3:
                    if (f1.isEmpty() && f2.trim().isEmpty() && f3.isEmpty()) {
                        toast("Remplis au moins un champ contact."); return;
                    }
                    msg = new NdefMessage(new NdefRecord(NdefRecord.TNF_MIME_MEDIA,
                        "text/vcard".getBytes(StandardCharsets.US_ASCII), new byte[0],
                        NdefPayloads.vCard(f1, f2, f3).getBytes(StandardCharsets.UTF_8)));
                    label = "contact"; break;
                default:
                    if (lastReadNdef == null) {
                        toast("Lis d'abord un tag avec contenu NDEF non protégé."); return;
                    }
                    msg = lastReadNdef;
                    label = "copie de " + lastReadUid; break;
            }
        } catch (Exception e) {
            toast("Contenu invalide : " + e.getMessage());
            return;
        }
        String confirm = "Écrire « " + label + " » (" + msg.getByteArrayLength()
            + " octets) sur le prochain tag approché ?\n\n"
            + "Le contenu actuel du tag sera remplacé."
            + (lockCheck.isChecked()
                ? "\n\n⚠️ VERROUILLAGE LECTURE SEULE : définitif et IRRÉVERSIBLE, "
                  + "le tag ne pourra plus jamais être modifié."
                : "");
        new AlertDialog.Builder(this)
            .setTitle("Confirmer l'écriture")
            .setMessage(confirm)
            .setPositiveButton("Oui, armer", (d, w) -> {
                pendingWrite = msg;
                pendingLabel = label;
                refreshStatus();
                toast("Approche le tag vierge.");
            })
            .setNegativeButton("Non", null)
            .show();
    }

    private void writeToTag(Tag tag) throws Exception {
        NdefMessage msg = pendingWrite;
        String label = pendingLabel;
        String uid = NdefPayloads.hex(tag.getId());
        Ndef ndef = Ndef.get(tag);
        if (ndef != null) {
            ndef.connect();
            if (!ndef.isWritable()) {
                ndef.close();
                pendingWrite = null;
                result.setText("❌ Tag " + uid + " en lecture seule (verrouillé ou protégé) : "
                    + "écriture impossible, rien n'a été modifié.");
                return;
            }
            if (msg.getByteArrayLength() > ndef.getMaxSize()) {
                ndef.close();
                result.setText("❌ Contenu trop grand : " + msg.getByteArrayLength()
                    + " octets, capacité du tag " + ndef.getMaxSize() + " octets. "
                    + "Écriture toujours armée : approche un tag plus grand ou annule.");
                return;
            }
            ndef.writeNdefMessage(msg);
            boolean locked = false;
            if (lockCheck.isChecked() && ndef.canMakeReadOnly()) {
                locked = ndef.makeReadOnly();
            }
            ndef.close();
            pendingWrite = null;
            result.setText("✅ Écrit sur " + uid + " : " + label
                + (lockCheck.isChecked()
                    ? (locked ? "\n🔒 Verrouillé en lecture seule (irréversible)."
                              : "\n⚠️ Verrouillage refusé par ce tag.")
                    : ""));
            addHistory("Écriture " + label + " → " + uid + (locked ? " (verrouillé)" : ""));
        } else {
            NdefFormatable fmt = NdefFormatable.get(tag);
            if (fmt == null) {
                pendingWrite = null;
                result.setText("❌ " + uid + " n'est pas un tag NDEF inscriptible "
                    + "(badge protégé ou technologie incompatible) : rien n'a été modifié.");
                return;
            }
            fmt.connect();
            if (lockCheck.isChecked()) fmt.formatReadOnly(msg);
            else fmt.format(msg);
            fmt.close();
            pendingWrite = null;
            result.setText("✅ Tag vierge " + uid + " formaté et écrit : " + label
                + (lockCheck.isChecked() ? "\n🔒 Verrouillé en lecture seule (irréversible)." : ""));
            addHistory("Écriture " + label + " → " + uid + " (formatage)");
        }
    }

    // ---------- Historique local ----------

    private SharedPreferences prefs() {
        return getSharedPreferences("badge-nfc", MODE_PRIVATE);
    }

    private void addHistory(String entry) {
        String stamp = new SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(new Date());
        String old = prefs().getString("history", "");
        String[] lines = old.isEmpty() ? new String[0] : old.split("\n");
        StringBuilder s = new StringBuilder(stamp).append("  ").append(entry);
        for (int i = 0; i < Math.min(lines.length, 49); i++)
            s.append('\n').append(lines[i]);
        prefs().edit().putString("history", s.toString()).apply();
        refreshHistory();
    }

    private void refreshHistory() {
        String h = prefs().getString("history", "");
        historyView.setText(h.isEmpty() ? "(vide)" : h);
    }

    // ---------- Mise à jour ----------

    private void checkUpdate() {
        toast("Vérification…");
        new Thread(() -> {
            try {
                UpdateChecker.Update u = UpdateChecker.checkLatest();
                runOnUiThread(() -> {
                    if (u.newer && u.apkUrl != null) {
                        new AlertDialog.Builder(this)
                            .setTitle("Mise à jour " + u.tag)
                            .setMessage("Une nouvelle version est disponible. Télécharger ?")
                            .setPositiveButton("Télécharger", (d, w) ->
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u.apkUrl))))
                            .setNegativeButton("Plus tard", null)
                            .show();
                    } else {
                        toast("À jour (v" + UpdateChecker.VERSION + ").");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Mise à jour non vérifiable : " + e.getMessage()));
            }
        }).start();
    }

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }
}
