package com.adesa.attendance.mail;

import com.adesa.attendance.config.MailProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentMailConfigTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(MailConfig.class)
            .withBean(MailProperties.class, RecruitmentMailConfigTest::accountMail)
            .withPropertyValues("enterprise.enabled=true", "enterprise.recruitment.enabled=true",
                    "enterprise.mail.enabled=true", "enterprise.mail.live-approved=true");

    @Test
    void missingHrCredentialsNeverFallBackToAccountMail() {
        context.run(app -> {
            assertThat(app.getBean(MailService.class).isDeliveryEnabled()).isTrue();
            assertThat(app.getBean(RecruitmentMailTransport.class).isDeliveryEnabled()).isFalse();
        });
    }

    @Test
    void recruitmentUsesDedicatedOAuthAccountAndSender() {
        context.withPropertyValues(
                "enterprise.recruitment.mail.provider=zoho-api",
                "enterprise.recruitment.mail.from=hr@example.test",
                "enterprise.recruitment.mail.zoho.data-center=US",
                "enterprise.recruitment.mail.zoho.account-id=222",
                "enterprise.recruitment.mail.zoho.client-id=example-hr-client",
                "enterprise.recruitment.mail.zoho.client-secret=synthetic-secret",
                "enterprise.recruitment.mail.zoho.refresh-token=synthetic-hr-token")
                .run(app -> {
                    MailService normal = app.getBean(MailService.class);
                    RecruitmentMailTransport hr = app.getBean(RecruitmentMailTransport.class);
                    assertThat(normal).isInstanceOf(SmtpMailService.class);
                    assertThat(hr.isDeliveryEnabled()).isTrue();
                    Object delegate = ReflectionTestUtils.getField(hr, "delegate");
                    assertThat(delegate).isInstanceOf(ZohoApiMailService.class);
                    assertThat(ReflectionTestUtils.getField(delegate, "from")).isEqualTo("hr@example.test");
                    var zoho = (MailProperties.Zoho) ReflectionTestUtils.getField(delegate, "zoho");
                    assertThat(zoho.getAccountId()).isEqualTo("222");
                });
    }

    private static MailProperties accountMail() {
        var settings = new MailProperties();
        settings.setHost("smtp.example.test");
        settings.setFrom("it@example.test");
        return settings;
    }
}
