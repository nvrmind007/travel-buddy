import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.time.LocalDate;
import java.util.Base64;

/**
 * XPLORE activation-code tool. Single file, Java 17, no dependencies.
 *
 *   java tools/XploreCodeTool.java keygen <dir>
 *   java tools/XploreCodeTool.java issue <privateKeyFile> --name "Client Name" --days 365
 *   java tools/XploreCodeTool.java check <publicKeyBase64> <code>
 *
 * Code format: "XB1-" + base64url(payloadJson) + "." + base64url(signature)   (ECDSA P-256, SHA256withECDSA, signature in DER form)
 * Keep private.pk8 secret and backed up. Never put it in the repo or in the app.
 */
public class XploreCodeTool {
    static final Base64.Encoder B64U = Base64.getUrlEncoder().withoutPadding();

    public static void main(String[] a) throws Exception {
        if (a.length == 0) usage();
        switch (a[0]) {
            case "keygen" -> keygen(a);
            case "issue" -> issue(a);
            case "check" -> check(a);
            case "trip" -> trip(a);
            case "checktrip" -> checktrip(a);
            default -> usage();
        }
    }

    static void usage() {
        System.err.println("""
            Usage:
              keygen <dir>                                   make private.pk8 and public.x509.b64 in <dir> (will not overwrite)
              issue <privateKeyFile> --name "Name" --days N  print an activation code (N=0 means never expires)
              check <publicKeyBase64> <code>                 check a code against a public key
              trip <privateKeyFile> <tripJsonFile>           sign a trip: prints the XPT1 code and writes the .xptrip file next to the json
              checktrip <publicKeyBase64> <codeOrFile>       check an XPT1 code (or a .xptrip file) against a public key""");
        System.exit(2);
    }

    static void keygen(String[] a) throws Exception {
        if (a.length < 2) usage();
        Path dir = Paths.get(a[1]);
        Path priv = dir.resolve("private.pk8"), pub = dir.resolve("public.x509.b64");
        if (Files.exists(priv) || Files.exists(pub)) { System.err.println("Refusing to overwrite existing keys in " + dir); System.exit(1); }
        Files.createDirectories(dir);
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = g.generateKeyPair();
        Files.write(priv, kp.getPrivate().getEncoded(), StandardOpenOption.CREATE_NEW);
        Files.writeString(pub, Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()), StandardOpenOption.CREATE_NEW);
        System.out.println("Keys written to " + dir + ". Back up private.pk8 somewhere safe and offline. Never share it.");
        System.out.println("Public key (goes in the app): " + Files.readString(pub));
    }

    static String arg(String[] a, String name, String def) {
        for (int i = 0; i < a.length - 1; i++) if (a[i].equals(name)) return a[i + 1];
        return def;
    }

    static String jsonEscape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.toString();
    }

    static void issue(String[] a) throws Exception {
        if (a.length < 2) usage();
        String name = arg(a, "--name", null);
        if (name == null || name.isBlank()) { System.err.println("--name is required"); System.exit(2); }
        int days = Integer.parseInt(arg(a, "--days", "365"));
        PrivateKey pk = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(Paths.get(a[1]))));
        long today = LocalDate.now().toEpochDay();
        byte[] rnd = new byte[8]; new SecureRandom().nextBytes(rnd);
        String id = B64U.encodeToString(rnd);
        long exp = days <= 0 ? 0 : today + days;
        String json = "{\"v\":1,\"id\":\"" + id + "\",\"name\":\"" + jsonEscape(name.trim()) + "\",\"tier\":\"MEMBER\",\"exp\":" + exp + ",\"iss\":" + today + "}";
        byte[] payload = json.getBytes(StandardCharsets.UTF_8);
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(pk); s.update(payload);
        System.out.println("XB1-" + B64U.encodeToString(payload) + "." + B64U.encodeToString(s.sign()));
    }

    /** Signs the trip file's bytes exactly as they are (minus a leading byte-order mark), so what is signed is what the app reads. */
    static void trip(String[] a) throws Exception {
        if (a.length < 3) usage();
        PrivateKey pk = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(Paths.get(a[1]))));
        Path in = Paths.get(a[2]);
        byte[] payload = Files.readAllBytes(in);
        if (payload.length >= 3 && (payload[0] & 0xFF) == 0xEF && (payload[1] & 0xFF) == 0xBB && (payload[2] & 0xFF) == 0xBF)
            payload = java.util.Arrays.copyOfRange(payload, 3, payload.length);
        String text = new String(payload, StandardCharsets.UTF_8).trim();
        if (!text.startsWith("{") || !text.contains("\"v\"")) { System.err.println("That does not look like trip JSON (needs \"v\":1)."); System.exit(2); }
        if (payload.length > 200 * 1024) { System.err.println("Trip is bigger than 200 KB."); System.exit(2); }
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(pk); s.update(payload);
        String code = "XPT1-" + B64U.encodeToString(payload) + "." + B64U.encodeToString(s.sign());
        String name = in.getFileName().toString();
        String outName = (name.endsWith(".json") ? name.substring(0, name.length() - 5) : name) + ".xptrip";
        Path out = in.toAbsolutePath().resolveSibling(outName);
        Files.writeString(out, code, StandardCharsets.UTF_8);
        System.out.println(code);
        System.err.println("Wrote " + out);
    }

    static void checktrip(String[] a) throws Exception {
        if (a.length < 3) usage();
        PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(a[1].trim())));
        String code = a[2].trim();
        Path p = Paths.get(a[2]);
        if (!code.startsWith("XPT1-") && Files.exists(p)) code = Files.readString(p, StandardCharsets.UTF_8).trim();
        code = code.replaceAll("\\s", "");
        if (!code.startsWith("XPT1-") || code.indexOf('.') < 0) { System.out.println("MALFORMED"); System.exit(1); }
        String[] parts = code.substring(5).split("\\.", 2);
        byte[] payload = Base64.getUrlDecoder().decode(parts[0]);
        byte[] sig = Base64.getUrlDecoder().decode(parts[1]);
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(pub); s.update(payload);
        boolean ok = s.verify(sig);
        System.out.println(ok ? "SIGNATURE OK" : "BAD SIGNATURE");
        System.out.println(new String(payload, StandardCharsets.UTF_8));
        if (!ok) System.exit(1);
    }

    static void check(String[] a) throws Exception {
        if (a.length < 3) usage();
        PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(a[1].trim())));
        String code = a[2].trim();
        if (!code.startsWith("XB1-") || code.indexOf('.') < 0) { System.out.println("MALFORMED"); System.exit(1); }
        String[] parts = code.substring(4).split("\\.", 2);
        byte[] payload = Base64.getUrlDecoder().decode(parts[0]);
        byte[] sig = Base64.getUrlDecoder().decode(parts[1]);
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(pub); s.update(payload);
        boolean ok = s.verify(sig);
        System.out.println(ok ? "SIGNATURE OK" : "BAD SIGNATURE");
        System.out.println(new String(payload, StandardCharsets.UTF_8));
        if (!ok) System.exit(1);
    }
}
