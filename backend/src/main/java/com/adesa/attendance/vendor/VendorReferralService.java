package com.adesa.attendance.vendor;

import java.io.IOException;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.adesa.attendance.enterprise.NotificationCentre;
import com.adesa.attendance.security.AuthenticatedEmployee;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class VendorReferralService {

    private static final int PAGE_SIZE = 50;
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final VendorCrypto crypto;
    private final NotificationCentre notifications;
    private final UUID reviewerId;

    public VendorReferralService(JdbcTemplate db, ObjectMapper mapper, VendorCrypto crypto,
            NotificationCentre notifications,
            @Value("${vendor.referral-reviewer-id:}") String reviewerId) {
        this.db = db;
        this.mapper = mapper;
        this.crypto = crypto;
        this.notifications = notifications;
        this.reviewerId = reviewerId.isBlank() ? null : UUID.fromString(reviewerId.strip());
    }

    public boolean canReview(AuthenticatedEmployee employee) {
        return reviewerId != null && reviewerId.equals(employee.employeeId());
    }

    public boolean acceptingReferrals() {
        return reviewerId != null && crypto.configured();
    }

    @Transactional
    public void submit(AuthenticatedEmployee employee, Submission input) {
        requireAvailable();
        Answers answers = validate(employee.fullName(), input);
        UUID id = input.requestId();
        byte[] payload;
        try {
            payload = crypto.seal(mapper.writeValueAsBytes(answers), purpose(id));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Could not encode vendor referral", error);
        }

        db.queryForObject("select set_config('enterprise.referral_submitter', ?, true)", String.class,
                employee.employeeId().toString());
        int inserted = db.update("""
                insert into enterprise_private.solutions_vendor_referral
                    (id, submitted_by, encrypted_answers) values (?, ?, ?)
                on conflict do nothing
                """, id, employee.employeeId(), payload);
        if (inserted == 1 && Boolean.TRUE.equals(db.queryForObject(
                "select exists(select from public.employees where id=? and is_active)", Boolean.class, reviewerId))) {
            notifications.publish(reviewerId, "GENERAL", "New vendor referral",
                    "A new ADESA Solutions vendor referral is ready for review.", "NORMAL", "VENDOR",
                    id, "/vendor-referrals?view=received", "vendor-referral-submitted:" + id);
        }
    }

    @Transactional(readOnly = true)
    public ReferralPage review(AuthenticatedEmployee employee, UUID before) {
        if (!canReview(employee)) {
            throw new AccessDeniedException("Vendor referral review is restricted.");
        }
        requireAvailable();
        db.queryForObject("select set_config('enterprise.referral_review', 'true', true)", String.class);
        List<Referral> rows = db.query("""
                select id, submitted_at, encrypted_answers
                from enterprise_private.solutions_vendor_referral
                where cast(? as uuid) is null or (submitted_at, id) < (
                    select submitted_at, id from enterprise_private.solutions_vendor_referral where id = ?
                )
                order by submitted_at desc, id desc limit ?
                """, (rs, row) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new Referral(id, rs.getObject("submitted_at", OffsetDateTime.class),
                    decode(id, rs.getBytes("encrypted_answers")));
        }, before, before, PAGE_SIZE + 1);
        return rows.size() <= PAGE_SIZE
                ? new ReferralPage(rows, null)
                : new ReferralPage(List.copyOf(rows.subList(0, PAGE_SIZE)), rows.get(PAGE_SIZE - 1).id());
    }

    private void requireAvailable() {
        if (!acceptingReferrals()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Vendor referrals are currently unavailable.");
        }
    }

    static Answers validate(String staffName, Submission input) {
        if (input.requestId() == null || !Boolean.TRUE.equals(input.permissionConfirmed())) {
            throw badRequest("Confirm that the vendor agreed to share their contact details.");
        }
        if (input.workedDirectly() == null) {
            throw badRequest("Indicate whether you have worked with the vendor directly.");
        }
        String phone = text(input.phone(), "the vendor phone or WhatsApp number", 32, true);
        if (!phone.matches("\\+?[0-9 ().-]+") || !phone.replaceAll("[^0-9]", "").matches("[0-9]{7,15}")) {
            throw badRequest("Enter a valid vendor phone or WhatsApp number.");
        }
        String workLink = text(input.workLink(), "the past work link", 500, false);
        if (!workLink.isEmpty()) {
            try {
                URI url = URI.create(workLink);
                if (!("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
                        || url.getHost() == null || url.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException error) {
                throw badRequest("Enter a complete link to examples of past work.");
            }
        }
        return new Answers(staffName, text(input.department(), "your department", 120, true),
                text(input.vendorName(), "the artisan or company name", 180, true), phone,
                text(input.trade(), "the trade or services offered", 500, true),
                text(input.baseLocation(), "where the vendor is based", 180, true),
                text(input.workLocations(), "where the vendor can work", 500, true),
                input.workedDirectly(),
                input.workedDirectly() ? text(input.jobDescription(), "the job you worked on", 1500, true) : "",
                workLink, true);
    }

    private static String text(String input, String field, int max, boolean required) {
        String value = input == null ? "" : input.strip();
        if (required && value.isBlank()) {
            throw badRequest("Enter " + field + ".");
        }
        if (value.length() > max || value.codePoints().anyMatch(c -> c < 32 && c != '\n' && c != '\r' && c != '\t')) {
            throw badRequest("Enter up to " + max + " characters for " + field + ".");
        }
        return value;
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private Answers decode(UUID id, byte[] payload) {
        try {
            return mapper.readValue(crypto.open(payload, purpose(id)), Answers.class);
        } catch (IOException error) {
            throw new IllegalStateException("Could not decode vendor referral", error);
        }
    }

    private static String purpose(UUID id) {
        return "solutions-vendor-referral:" + id;
    }

    public record Submission(UUID requestId, String department, String vendorName, String phone, String trade,
            String baseLocation, String workLocations, Boolean workedDirectly, String jobDescription,
            String workLink, Boolean permissionConfirmed) {}

    public record Answers(String staffName, String department, String vendorName, String phone, String trade,
            String baseLocation, String workLocations, boolean workedDirectly, String jobDescription,
            String workLink, boolean permissionConfirmed) {}

    public record Referral(UUID id, OffsetDateTime submittedAt, Answers answers) {}
    public record ReferralPage(List<Referral> referrals, UUID nextCursor) {}
}
