package com.adesa.attendance.vendor;

import com.adesa.attendance.common.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class VendorPublicSessionTest {
    private static final String KEY = "synthetic-vendor-gateway-key";
    private static final String SESSION = "/api/v1/vendor/public/session";

    private final VendorService service = mock(VendorService.class);
    private MockMvc http;

    @BeforeEach
    void setUp() {
        http = MockMvcBuilders.standaloneSetup(new VendorPublicController(service, KEY, true))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void anonymousVisitorReceivesInvitationPromptState() throws Exception {
        when(service.state("", "MEDIA")).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Vendor record or link not found."));
        http.perform(get(SESSION)
                        .header("X-Vendor-Gateway", KEY)
                        .header("X-Vendor-Site", "MEDIA")
                        .header("X-Vendor-Client", "test-client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invitationRequired").value(true))
                .andExpect(jsonPath("$.session").doesNotExist());

        verify(service).available();
        verify(service).rate(SESSION + ":test-client", 180);
        verify(service, never()).state(anyString(), anyString());
    }

    @Test
    void existingSessionIsStillResolvedForTheRequestedSite() throws Exception {
        when(service.state("vendor-token", "ENERGY")).thenReturn(Map.of("subsidiary", "ENERGY"));

        http.perform(get(SESSION)
                        .header("X-Vendor-Gateway", KEY)
                        .header("X-Vendor-Site", "ENERGY")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer vendor-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subsidiary").value("ENERGY"))
                .andExpect(jsonPath("$.invitationRequired").doesNotExist());
    }
}
