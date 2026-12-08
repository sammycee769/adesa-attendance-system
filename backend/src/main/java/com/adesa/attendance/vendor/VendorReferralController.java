package com.adesa.attendance.vendor;

import java.util.UUID;
import java.util.Map;

import com.adesa.attendance.security.AuthenticatedEmployee;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/vendor-referrals")
public class VendorReferralController {

    private final VendorReferralService referrals;

    public VendorReferralController(VendorReferralService referrals) {
        this.referrals = referrals;
    }

    @GetMapping("/access")
    public ResponseEntity<Access> access(@AuthenticationPrincipal AuthenticatedEmployee employee) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Access(referrals.canReview(employee), referrals.acceptingReferrals()));
    }

    @PostMapping
    public ResponseEntity<Void> submit(@AuthenticationPrincipal AuthenticatedEmployee employee,
            @RequestBody VendorReferralService.Submission submission) {
        referrals.submit(employee, submission);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping
    public ResponseEntity<VendorReferralService.ReferralPage> review(
            @AuthenticationPrincipal AuthenticatedEmployee employee, @RequestParam(required = false) UUID before) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(referrals.review(employee, before));
    }

    public record Access(boolean canReview, boolean acceptingReferrals) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> policyError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
                .body(Map.of("message", error.getReason()));
    }
}
