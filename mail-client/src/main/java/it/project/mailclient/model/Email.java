package it.project.mailclient.model;

import java.util.List;
import java.util.Objects;

public record Email(String id, String sender, List<String> recipients,
                    String subject, String body, String sentAt) {
    public Email {
        Objects.requireNonNull(id);
        Objects.requireNonNull(sender);
        recipients = List.copyOf(recipients);
        subject = Objects.requireNonNullElse(subject, "");
        body = Objects.requireNonNullElse(body, "");
        sentAt = Objects.requireNonNullElse(sentAt, "");
    }
    @Override public String toString() {
        return sender + " — " + (subject.isBlank() ? "(senza oggetto)" : subject);
    }
}
