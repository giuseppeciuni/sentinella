package com.ciunix.sentinella;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

/**
 * Collaudo su PC del controllo guidato, senza Android: salvataggio, conti, che cosa finisce nel
 * resoconto e che cosa no, struttura del PDF.
 * Uso: java -cp OUT com.ciunix.sentinella.RoomTest [dove scrivere il PDF di esempio]
 */
public class RoomTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final long START =
        ZonedDateTime.of(2026, 12, 16, 16, 2, 0, 0, ROME).toInstant().toEpochMilli();
    private static final long MINUTE = 60000L;
    private static final String CAMERA = "mac:44:19:B6:12:34:56";

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        testSaving();
        testSummary();
        testNetwork();
        testTrackers();
        testNfc();
        byte[] pdf = testPdf();
        if (args.length > 0) {
            Files.write(Paths.get(args[0]), pdf);
        }
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("Tutti i test superati");
    }

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failures = failures + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    // ---------------------------------------------------------------- dati finti

    /** Il router, il telefono di un'altra persona e, se serve, una telecamera. */
    private static Verdict.Input network(boolean camera) {
        NetworkScanner.Result scan = new NetworkScanner.Result();
        NetworkScanner.Device router = new NetworkScanner.Device("192.168.1.1");
        router.gateway = true;
        scan.devices.add(router);
        NetworkScanner.Device phone = new NetworkScanner.Device("192.168.1.24");
        phone.mac = "9E:22:71:40:5D:11";
        phone.offerName("iPhone di Anna", 3);
        scan.devices.add(phone);
        if (camera) {
            NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.64");
            device.mac = "44:19:B6:12:34:56";
            device.vendor = "Hikvision";
            device.offerName("IPC Salotto", 3);
            device.addCamera("Trasmette video in rete (servizio RTSP attivo)", 65);
            scan.devices.add(device);
        }
        Verdict.Input input = new Verdict.Input();
        input.networkName = "Casa Vacanze Mare";
        input.scan = scan;
        input.networks = new ArrayList<RadioRules.WifiNet>();
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        return input;
    }

    private static void take(RoomCheck check, RoomCheck.Stop stop, Verdict.Input input,
                             int minutes) {
        check.take(stop, Verdict.build(input), input, START + minutes * MINUTE);
    }

    private static void answer(RoomCheck check, RoomCheck.Stop stop, RoomCheck.Answer answer,
                               int minutes) {
        check.setAnswer(stop, answer, START + minutes * MINUTE);
    }

    private static RoomCheck sample() {
        RoomCheck check = new RoomCheck(START, ROME);
        check.place = "Hôtel Marè, stanza 214";
        take(check, RoomCheck.Stop.NETWORK, network(true), 1);
        answer(check, RoomCheck.Stop.CEILING, RoomCheck.Answer.SOMETHING, 3);
        check.point(RoomCheck.Stop.CEILING).note = "Il rilevatore di fumo sopra il letto ha un "
            + "forellino lucido sul lato, rivolto verso il cuscino. Non c'è né una spia né "
            + "un'etichetta.\nIn corridoio ce n'è uno uguale, ma lì il foro non c'è: dev'essere "
            + "così già da prima del mio arrivo, più o meno alle 15.";
        for (int index = 1; index <= 3; index++) {
            check.addPhoto(RoomCheck.Stop.CEILING, "foto-" + index + ".jpg",
                START + 3 * MINUTE + index * 9000L);
        }
        answer(check, RoomCheck.Stop.SOCKETS, RoomCheck.Answer.FINE, 5);
        check.point(RoomCheck.Stop.SOCKETS).note = "Caricabatterie dell'albergo, modello "
            + "https://esempio.invalid/caricabatterie/usb-c-quattro-porte-con-luce-notturna-"
            + "integrata-e-sensore-di-movimento-versione-europea-2026";
        check.addPhoto(RoomCheck.Stop.SOCKETS, "foto-4.jpg", START + 5 * MINUTE);
        answer(check, RoomCheck.Stop.BED, RoomCheck.Answer.FINE, 6);
        answer(check, RoomCheck.Stop.OBJECTS, RoomCheck.Answer.FINE, 8);
        answer(check, RoomCheck.Stop.BATHROOM, RoomCheck.Answer.FINE, 9);
        answer(check, RoomCheck.Stop.DARK, RoomCheck.Answer.FINE, 11);
        answer(check, RoomCheck.Stop.DOOR, RoomCheck.Answer.FINE, 12);
        answer(check, RoomCheck.Stop.CABLES, RoomCheck.Answer.SKIPPED, 12);
        check.finished = START + 13 * MINUTE;
        return check;
    }

    private static String report(RoomCheck check) {
        StringBuilder all = new StringBuilder();
        for (Pdf.Block block : check.report(Lang.IT)) {
            all.append(block.text).append(" | ").append(block.value).append('\n');
        }
        return all.toString();
    }

    // ---------------------------------------------------------------- casi

    private static void testSaving() {
        RoomCheck check = sample();
        check.place = "Pensione \\ «L'Àncora» | n° 3";
        check.point(RoomCheck.Stop.BED).note = "prima riga\nseconda | riga \\n 🙂\n";
        check.at = null;
        check.photosFor = RoomCheck.Stop.BATHROOM;
        String saved = check.serialize();
        RoomCheck again = RoomCheck.parse(START, saved);
        check("Salvataggio: si rilegge identico", saved, again.serialize());
        check("Salvataggio: caratteri strani nel posto", check.place, again.place);
        check("Salvataggio: caratteri strani in una nota", check.point(RoomCheck.Stop.BED).note,
            again.point(RoomCheck.Stop.BED).note);
        check("Salvataggio: stesso resoconto", report(check), report(again));

        RoomCheck rescued = RoomCheck.parse(START, "robaccia\nC|x\nS|CANTINA|FINE|1|\n"
            + "P|foto-9.jpg|1\nS|BED|FINE|1|ecco\nP|../controllo.txt|1\nP|foto-8.jpg|1\nS|\nX|a");
        check("File rovinato: resta ciò che è sano", "ecco, foto: 1",
            rescued.point(RoomCheck.Stop.BED).note + ", foto: " + rescued.photos().size());
    }

    /** Un'etichetta NFC letta va nel punto, si salva, e il resoconto la riporta così com'è. */
    private static void testNfc() {
        RoomCheck check = sample();
        byte[] link = {(byte) 0xD1, 1, 22, 'U', 4, 'f', 'o', 'u', 'n', 'd', '.', 'a', 'p', 'p',
            'l', 'e', '.', 'c', 'o', 'm', '/', '?', 's', '=', 'X', '1'};
        check.addReading(RoomCheck.Stop.BELONGINGS, START + 60000, "04 A1", NfcTag.read(link));
        String saved = check.serialize();
        RoomCheck again = RoomCheck.parse(START, saved);
        check("NFC: si rilegge identica", saved, again.serialize());
        String text = report(again);
        check("NFC: nel resoconto l'indirizzo, il parametro e il forse AirTag", "true true true",
            text.contains("Indirizzo: https://found.apple.com/?s=X1") + " "
            + text.contains("s = X1") + " " + text.contains("forse un AirTag"));
        RoomCheck old = RoomCheck.parse(START, saved.replaceAll("(?m)^[NI]\\|.*\\n", ""));
        check("NFC: chi non conosce quelle righe legge il resto uguale", report(sample()),
            report(old));
    }

    private static void testSummary() {
        RoomCheck check = new RoomCheck(START, ROME);
        check("Conti: nulla guardato", "Nessun punto guardato", check.summary(Lang.IT));
        check("Conti: due cose da chiarire",
            "8 punti su 10 guardati, in 2 c'è qualcosa da chiarire", sample().summary(Lang.IT));
        check("Conti: in inglese", "8 stops out of 10 checked, 2 need clearing up",
            sample().summary(Lang.EN));
        for (RoomCheck.Stop stop : RoomCheck.Stop.values()) {
            answer(check, stop, RoomCheck.Answer.FINE, 1);
        }
        answer(check, RoomCheck.Stop.NETWORK, RoomCheck.Answer.PARTIAL, 1);
        check("Conti: ciò che è parziale si dice",
            "10 punti su 10 guardati (1 solo in parte), nessun sospetto trovato",
            check.summary(Lang.IT));
        check("Dopo l'ultimo punto tocca a quello rimasto indietro", RoomCheck.Stop.BELONGINGS,
            sample().next(RoomCheck.Stop.CEILING));
        check("Nome del file", "Sentinella-Hotel-Mare-stanza-214-2026-12-16",
            sample().fileName());
    }

    private static void testNetwork() {
        RoomCheck check = sample();
        String text = report(check);
        check("Rete: la telecamera con indirizzo, marca e indizi", true,
            text.contains("IPC Salotto · Probabile telecamera")
                && text.contains("44:19:B6:12:34:56") && text.contains("Hikvision")
                && text.contains("servizio RTSP attivo"));
        check("Rete: degli altri solo il numero", true, text.contains("Dispositivi in rete | 3")
            && !text.contains("Anna") && !text.contains("9E:22") && !text.contains("1.24"));
        check("Il resoconto si chiude con i suoi limiti", true,
            text.trim().endsWith(RoomCheck.closing(Lang.IT) + " |"));
        Set<String> mine = new HashSet<String>(Collections.singleton(CAMERA));
        check.setAccepted(mine);
        check("Rete: ciò che la persona riconosce non è più un sospetto", "FINE, false",
            check.point(RoomCheck.Stop.NETWORK).answer + ", " + report(check).contains("IPC"));

        Verdict.Input hidden = network(false);
        hidden.scan.devices.remove(1);
        take(check, RoomCheck.Stop.NETWORK, hidden, 2);
        check("Rete che nasconde i dispositivi: solo in parte", RoomCheck.Answer.PARTIAL,
            check.point(RoomCheck.Stop.NETWORK).answer);
        Verdict.Input offline = new Verdict.Input();
        take(check, RoomCheck.Stop.NETWORK, offline, 2);
        check("Senza Wi-Fi: solo in parte, e i conti non dicono zero", "PARTIAL, true",
            check.point(RoomCheck.Stop.NETWORK).answer + ", "
                + report(check).contains("Dispositivi in rete | Non controllati"));
    }

    /** Un tracker lontano dal proprietario, mentre la persona non trova nulla fra le sue cose. */
    private static void testTrackers() {
        Verdict.Input input = network(true);
        byte[] lost = new byte[27];
        lost[0] = 0x12;
        lost[1] = 0x19;
        lost[2] = 0x10;
        input.bluetooth.add(RadioRules.classifyBle("C1:00:00:00:00:01", "", -52, lost,
            new HashMap<Integer, byte[]>(), new HashSet<Integer>()));
        RoomCheck check = new RoomCheck(START, ROME);
        take(check, RoomCheck.Stop.BELONGINGS, input, 12);
        RoomCheck.Point point = check.point(RoomCheck.Stop.BELONGINGS);
        check("Tracker: solo i tracker, e alle proprie cose risponde la persona", "NONE, 1",
            point.answer + ", " + point.findings.active().size());
        answer(check, RoomCheck.Stop.BELONGINGS, RoomCheck.Answer.FINE, 13);
        check("Tracker: una risposta tranquilla non cancella ciò che ha trovato il telefono",
            "1 punto su 10 guardato, ma il telefono ha trovato qualcosa da verificare",
            check.summary(Lang.IT));
    }

    // ---------------------------------------------------------------- PDF

    private static byte[] testPdf() throws IOException {
        check("Lettere fuori da Helvetica", "Caffè ? \u0096 \u0093ok\u0094 \u0080 ?",
            Pdf.encode("Caffè 🙂️ – “ok” € ж"));
        RoomCheck check = sample();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Pdf pdf = new Pdf(out, check.reportTitle(Lang.IT), Lang.IT,
            ZonedDateTime.of(2026, 12, 16, 16, 20, 0, 0, ROME));
        List<byte[]> photos = new ArrayList<byte[]>();
        for (Pdf.Block block : check.report(Lang.IT)) {
            if (block.kind == Pdf.Kind.PHOTO) {
                byte[] jpeg = picture(photos.size());
                photos.add(jpeg);
                pdf.addPhoto(jpeg, block.text, "SHA-256 3f79bb7b435b05321651daefd374cdc681dc06faa"
                    + "65e374e38337b88ca046dea");
            } else {
                pdf.add(block);
            }
        }
        pdf.finish();
        byte[] bytes = out.toByteArray();
        // Un carattere per byte: così le posizioni nel testo sono quelle nel file
        String file = new String(bytes, StandardCharsets.ISO_8859_1);
        check("PDF: intestazione e fine", true,
            file.startsWith("%PDF-1.4\n") && file.endsWith("%%EOF\n"));
        check("PDF: ogni oggetto è dove dice l'indice", 0, misplaced(file));
        int pages = file.split("/Type /Page /", -1).length - 1;
        check("PDF: più pagine, tutte contate", true,
            pages > 1 && file.contains("/Type /Pages /Count " + pages + " "));
        int intact = 0;
        for (byte[] photo : photos) {
            if (file.contains(new String(photo, StandardCharsets.ISO_8859_1))) {
                intact = intact + 1;
            }
        }
        check("PDF: le foto entrano intatte", 4, intact);
        check("PDF: accenti e virgolette", true, file.contains("(Hôtel Marè, stanza 214)")
            && file.contains("dell'albergo") && file.contains("«Il rilevatore"));
        check("PDF: nessuna riga esce dal foglio", 0, overflowing(file));
        return bytes;
    }

    /** Quanti oggetti non stanno alla posizione scritta nell'indice. */
    private static int misplaced(String file) {
        int index = Integer.parseInt(file.substring(file.lastIndexOf("startxref") + 10,
            file.lastIndexOf("%%EOF")).trim());
        String[] lines = file.substring(index).split("\n");
        int count = Integer.parseInt(lines[1].split(" ")[1]);
        int wrong = 0;
        for (int number = 1; number < count; number++) {
            String entry = lines[2 + number];
            int offset = Integer.parseInt(entry.substring(0, 10));
            if (entry.length() != 19 || !file.startsWith(number + " 0 obj\n", offset)) {
                wrong = wrong + 1;
            }
        }
        return wrong;
    }

    private static int overflowing(String file) {
        Matcher line = Pattern.compile("/F([12]) ([0-9.]+) Tf [0-9. ]+rg 1 0 0 1 ([0-9.]+) "
            + "([0-9.]+) Tm \\((.*)\\) Tj").matcher(file);
        int wrong = 0;
        while (line.find()) {
            String text = line.group(5).replaceAll("\\\\(.)", "$1");
            double right = Double.parseDouble(line.group(3))
                + Pdf.width(text, line.group(1).equals("2"), Double.parseDouble(line.group(2)));
            if (right > 595.28 - 50) {
                wrong = wrong + 1;
            }
        }
        return wrong;
    }

    /** Un soffitto con il rilevatore di fumo: prima in verticale, poi in orizzontale. */
    private static byte[] picture(int number) throws IOException {
        int width = 1200;
        int height = 1600;
        if (number % 2 == 1) {
            width = 1600;
            height = 1200;
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        pen.setPaint(new GradientPaint(0, 0, new Color(232, 228, 219), width, height,
            new Color(170, 164, 150)));
        pen.fillRect(0, 0, width, height);
        int size = 380 + number * 60;
        pen.setColor(new Color(250, 250, 247));
        pen.fillOval((width - size) / 2, (height - size) / 2, size, size);
        pen.setColor(new Color(150, 148, 140));
        pen.setStroke(new BasicStroke(6));
        pen.drawOval((width - size) / 2, (height - size) / 2, size, size);
        pen.setColor(new Color(20, 20, 24));
        pen.fillOval(width / 2 + size / 4, height / 2 + size / 8, 22, 22);
        pen.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }
}
