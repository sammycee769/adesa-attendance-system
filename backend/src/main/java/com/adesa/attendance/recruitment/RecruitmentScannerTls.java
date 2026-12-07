package com.adesa.attendance.recruitment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Base64;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

import org.springframework.core.env.Environment;

/** Limits the scanner's client credentials and trust anchor to its own TLS connection. */
final class RecruitmentScannerTls {
    private static final String PREFIX = "enterprise.recruitment.scanning.tls.";

    private RecruitmentScannerTls() {}

    static SSLSocketFactory configure(Environment environment) {
        if (!environment.getProperty(PREFIX + "enabled", Boolean.class, false)) {
            return null;
        }
        String keyStore = environment.getProperty(PREFIX + "client-key-store", "");
        String ca = environment.getProperty(PREFIX + "server-ca", "");
        char[] password = environment.getProperty(PREFIX + "client-key-store-password", "").toCharArray();
        byte[] clientBytes = null;
        try {
            if (keyStore.isBlank() || ca.isBlank() || password.length == 0) {
                throw new IllegalArgumentException("Incomplete scanner TLS credentials");
            }
            clientBytes = Base64.getDecoder().decode(keyStore);
            KeyStore client = KeyStore.getInstance("PKCS12");
            client.load(new ByteArrayInputStream(clientBytes), password);
            if (client.size() != 1 || !client.isKeyEntry(client.aliases().nextElement())) {
                throw new IllegalArgumentException("Scanner key store must contain one client private key");
            }
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(client, password);

            var certificates = CertificateFactory.getInstance("X.509");
            var serverCa = (X509Certificate) certificates.generateCertificate(
                    new ByteArrayInputStream(Base64.getDecoder().decode(ca)));
            serverCa.checkValidity();
            if (serverCa.getBasicConstraints() < 0) {
                throw new IllegalArgumentException("Scanner trust anchor must be a CA certificate");
            }
            KeyStore trust = KeyStore.getInstance("PKCS12");
            trust.load(null, null);
            trust.setCertificateEntry("scanner-ca", serverCa);
            TrustManagerFactory server = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            server.init(trust);

            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), server.getTrustManagers(), null);
            return context.getSocketFactory();
        } catch (GeneralSecurityException | IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Recruitment scanner TLS requires a valid client key store and server CA");
        } finally {
            Arrays.fill(password, '\0');
            if (clientBytes != null) {
                Arrays.fill(clientBytes, (byte) 0);
            }
        }
    }
}
