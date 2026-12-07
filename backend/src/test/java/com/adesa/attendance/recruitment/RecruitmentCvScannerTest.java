package com.adesa.attendance.recruitment;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentCvScannerTest {
    @Test
    void requiresACompleteRecognisedScannerReply() throws Exception {
        assertThat(result("stream: OK\0")).isEqualTo("CLEAN");
        assertThat(result("stream: Test-Signature FOUND\0")).isEqualTo("REJECTED");

        for (String reply : List.of("stream: OK", "stream: ERROR\0", "anything FOUND\0",
                "stream: " + "x".repeat(1024) + " FOUND\0")) {
            assertThat(result(reply)).isEqualTo("QUARANTINED");
        }
    }

    private String result(String reply) throws Exception {
        return RecruitmentCvScanner.readResult(new ByteArrayInputStream(reply.getBytes(StandardCharsets.US_ASCII)));
    }
}
