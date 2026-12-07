package com.adesa.attendance.mail;

/** Keeps recruitment delivery separate from the application's default mail transport. */
public final class RecruitmentMailTransport {
    private final MailService delegate;

    public RecruitmentMailTransport(MailService delegate) {
        this.delegate = delegate;
    }

    public boolean isDeliveryEnabled() {
        return delegate != null && delegate.isDeliveryEnabled();
    }

    public void send(String to, String subject, String textBody, String htmlBody) {
        if (!isDeliveryEnabled()) throw new IllegalStateException("HR mail delivery is disabled");
        delegate.send(to, subject, textBody, htmlBody);
    }
}
