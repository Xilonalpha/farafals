import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipFile;

/** Verify the signed AAB payload, not just the presence of a signature block. */
class VerifyUploadCertificate {
    public static void main(String[] args) throws Exception {
        byte[] expected = HexFormat.of().parseHex(args[1]);
        if (expected.length != 32) throw new IllegalArgumentException("Expected SHA-256");
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        try (JarFile jar = new JarFile(Path.of(args[0]).toFile(), true, ZipFile.OPEN_READ)) {
            int verified = 0;
            for (JarEntry entry : jar.stream().toList()) {
                String name = entry.getName().toUpperCase(Locale.ROOT);
                if (entry.isDirectory() || name.equals("META-INF/MANIFEST.MF")
                        || name.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")
                        || name.matches("META-INF/SIG-[^/]+")) continue;
                try (InputStream input = jar.getInputStream(entry)) {
                    input.transferTo(OutputStream.nullOutputStream());
                }
                CodeSigner[] signers = entry.getCodeSigners();
                if (signers == null || signers.length != 1)
                    throw new SecurityException("Expected exactly one signer for " + entry.getName());
                List<? extends java.security.cert.Certificate> chain = signers[0].getSignerCertPath().getCertificates();
                if (chain.isEmpty() || !MessageDigest.isEqual(expected, sha256.digest(chain.get(0).getEncoded())))
                    throw new SecurityException("Upload certificate does not match Play Console");
                verified++;
            }
            if (verified == 0) throw new SecurityException("No verified bundle payload");
            System.out.println("Verified upload certificate across " + verified + " bundle entries.");
        }
    }
}
