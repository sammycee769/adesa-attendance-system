package com.adesa.attendance.recruitment;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class RecruitmentMailContent {
    private static final DateTimeFormatter INTERVIEW_TIME = DateTimeFormatter
            .ofPattern("EEEE, d MMMM uuuu 'at' HH:mm 'UTC'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    private RecruitmentMailContent() {}

    public record Message(String subject, String text) {}

    public record InterviewDraft(String subject, String message, String details, String closing) {
        public Message compose(String editedSubject, String editedMessage, String editedClosing) {
            String body = editedMessage + "\n\n" + details;
            if (!editedClosing.isBlank()) body += "\n\n" + editedClosing;
            return new Message(editedSubject, body);
        }
    }

    public static InterviewDraft interview(String firstName, String title, Instant startsAt, int minutes, String location,
            String details, String reference) {
        String joiningInstructions = details.isBlank() ? "" : "\nJoining instructions: " + details;
        String subject = "ADESA interview invitation: " + title;
        return new InterviewDraft(subject.substring(0, Math.min(subject.length(), 180)),
                "Hello " + firstName + ",\n\nWe’d like to invite you to interview for the " + title + " role at ADESA.",
                "Date and time: " + INTERVIEW_TIME.format(startsAt) + "\nDuration: " + minutes
                + " minutes\nVenue or meeting link: " + location + joiningInstructions
                + "\n\nApplication reference: " + reference,
                "Please reply to this email if you need to reschedule.\n\nKind regards,\nADESA Human Resources");
    }

    public static String html(String body) {
        return "<div style='font-family:Arial,sans-serif;color:#11243f;padding:24px'>"
                + "<h2>ADESA HQ – Home</h2><p>Enterprise Management Platform</p><p style='white-space:pre-wrap'>"
                + body.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                + "</p><hr/><small>ADESA Holdings · Human Resources</small></div>";
    }
}
