package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.reporting.application.AlertEmailSender;
import com.api.servicecompliance.reporting.domain.model.Alert;
import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.core.net.RequestOptions;
import com.resend.services.emails.model.CreateEmailOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ResendAlertEmailSender implements AlertEmailSender {
    private final String apiKey;
    private final String fromEmail;
    private final Resend resend;

    public ResendAlertEmailSender(@Value("${app.resend.api-key:}") String apiKey,
                                  @Value("${app.resend.from-email:}") String fromEmail) {
        this.apiKey = apiKey;
        this.fromEmail = fromEmail;
        this.resend = apiKey.isBlank() ? null : new Resend(apiKey);
    }

    @Override
    public String send(Alert alert, User recipient) {
        requireConfiguration();
        String html = "<p>Hola " + escape(recipient.getFullName()) + ",</p>"
                + "<p>" + escape(alert.getTitle()) + ".</p>"
                + "<p>Tipo: <strong>" + escape(alert.getEventType().name()) + "</strong></p>"
                + "<p>Recurso: " + escape(alert.getResourceType()) + " #" + alert.getResourceId() + "</p>"
                + "<p>Ocurrencia: " + escape(alert.getOccurredAt().toString()) + "</p>";
        CreateEmailOptions email = CreateEmailOptions.builder()
                .from(fromEmail)
                .to(recipient.getEmail())
                .subject("Opervia: " + alert.getTitle())
                .html(html)
                .build();
        try {
            return resend.emails().send(email, RequestOptions.builder()
                    .setIdempotencyKey("alert/" + alert.getId()).build()).getId();
        } catch (ResendException exception) {
            throw new IllegalStateException("Resend rejected alert delivery", exception);
        }
    }

    private void requireConfiguration() {
        if (apiKey.isBlank() || fromEmail.isBlank()) {
            throw new IllegalStateException("Resend alert delivery is not configured");
        }
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
