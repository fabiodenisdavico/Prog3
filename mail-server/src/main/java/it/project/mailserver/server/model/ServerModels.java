package it.project.mailserver.server.model;

import java.util.*;

public final class ServerModels {
    private ServerModels() {}
    public record Request(String operation, String account, String cursor, String emailId,
                          List<String> recipients, String subject, String body,
                          String requestId, int limit) {}
    public record Email(String id, String sender, List<String> recipients,
                        String subject, String body, String sentAt) {}
    public record Response(boolean ok, String code, String message, List<Email> emails,
                           String nextCursor, boolean hasMore) {
        public static Response success(String message) {
            return new Response(true, "OK", message, null, null, false);
        }
        public static Response error(String code, String message) {
            return new Response(false, code, message, null, null, false);
        }
    }
    public static final class Delivery {
        public long sequence;
        public Email email;
        public Delivery(long sequence, Email email) { this.sequence = sequence; this.email = email; }
    }
    public static final class Mailbox {
        public long nextSequence = 1;
        public List<Delivery> deliveries = new ArrayList<>();
    }
    public static final class SendReceipt {
        public String fingerprint;
        public SendReceipt(String fingerprint) { this.fingerprint = fingerprint; }
    }
    public static final class State {
        public Map<String, Mailbox> mailboxes = new LinkedHashMap<>();
        public Map<String, SendReceipt> sendReceipts = new HashMap<>();
    }
}
