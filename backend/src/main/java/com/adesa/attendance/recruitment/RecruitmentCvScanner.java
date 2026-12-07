package com.adesa.attendance.recruitment;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** ClamAV INSTREAM. An unavailable scanner never authorises a download. */
@Component
@ConditionalOnProperty(
        name = {"enterprise.enabled", "enterprise.recruitment.enabled", "enterprise.recruitment.scanning.enabled"},
        havingValue = "true")
public class RecruitmentCvScanner {
    private final RecruitmentCvVault vault;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final String host;
    private final int port;
    private final SSLSocketFactory tls;

    public RecruitmentCvScanner(JdbcTemplate db, TransactionTemplate tx, RecruitmentCvVault vault,
            @Value("${enterprise.recruitment.scanning.host:127.0.0.1}") String host,
            @Value("${enterprise.recruitment.scanning.port:3310}") int port, Environment environment) {
        this.db = db;
        this.tx = tx;
        this.vault = vault;
        this.host = host;
        this.port = port;
        this.tls = RecruitmentScannerTls.configure(environment);
    }

    @Scheduled(fixedDelayString = "${enterprise.recruitment.scanning.interval-ms:30000}")
    public void scan() {
        tx.executeWithoutResult(transaction -> {
            var rows = db.queryForList("""
                    select id,cv_bytes from enterprise_private.candidate
                    where scan_status='QUARANTINED' and scan_retry_after<=now()
                    order by scan_retry_after,submitted_at for update skip locked limit 1
                    """);
            if (rows.isEmpty()) return;
            var row = rows.getFirst();
            UUID id = (UUID) row.get("id");

            String result;
            try {
                result = scan(vault.open(id, (byte[]) row.get("cv_bytes")));
            } catch (IOException | IllegalStateException failure) {
                // Keep the file quarantined and allow the next candidate to be scanned.
                result = "QUARANTINED";
            }

            if ("QUARANTINED".equals(result)) {
                db.update("""
                        update enterprise_private.candidate
                        set scan_note='Scan unavailable; retry scheduled',scan_retry_after=now()+interval '5 minutes'
                        where id=?
                        """, id);
                return;
            }
            db.update("""
                    update enterprise_private.candidate
                    set scan_status=?,scan_note='ClamAV INSTREAM',scan_at=now() where id=?
                    """, result, id);
            db.update("insert into enterprise_private.recruitment_history(candidate_id,action,detail) values(?,'CV_SCAN',?)",
                    id, result);
        });
    }

    String scan(byte[] data) throws IOException {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(10000);
            if (tls == null) {
                return stream(socket, data);
            }
            try (var secure = (SSLSocket) tls.createSocket(socket, host, port, true)) {
                secure.setSoTimeout(10000);
                var parameters = secure.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                secure.setSSLParameters(parameters);
                secure.startHandshake();
                return stream(secure, data);
            }
        }
    }

    private static String stream(Socket socket, byte[] data) throws IOException {
        var output = new DataOutputStream(socket.getOutputStream());
        output.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
        for (int offset = 0; offset < data.length; offset += 8192) {
            int size = Math.min(8192, data.length - offset);
            output.writeInt(size);
            output.write(data, offset, size);
        }
        output.writeInt(0);
        output.flush();
        return readResult(socket.getInputStream());
    }

    static String readResult(InputStream stream) throws IOException {
        var reply = new ByteArrayOutputStream();
        while (reply.size() < 1024) {
            int next = stream.read();
            if (next < 0) break;
            if (next == 0) {
                String result = reply.toString(StandardCharsets.US_ASCII);
                if (result.equals("stream: OK")) return "CLEAN";
                if (result.startsWith("stream: ") && result.endsWith(" FOUND")) return "REJECTED";
                break;
            }
            reply.write(next);
        }
        return "QUARANTINED";
    }
}
