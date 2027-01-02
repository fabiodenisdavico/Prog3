package it.project.mailserver.server.model;

import java.util.*;

public final class ServerModels {
    private ServerModels() {}
    public record Request(String operation, String account, String cursor, String emailId,
                          List<String> recipients, String subject, String body,
                          String requestId, int limit, String clientId) {}
    public record Email(String id, String sender, List<String> recipients,
                        String subject, String body, String sentAt) {}

    public record Response(boolean ok, String code, String message, List<Email> emails,
                           String nextCursor, boolean hasMore, List<String> unreadEmailIds) {
        public static Response success(String message) {
            return new Response(true, "OK", message, null, null, false, null);
        }
        public static Response error(String code, String message) {
            return new Response(false, code, message, null, null, false, null);
        }
    }

    public static final class Mailbox {
        public long nextSequence = 1; // prossimo numero progressivo che viene assegnato a una nuova email ricevuta.
        public Map<String, Long> unreadIds = new LinkedHashMap<>(); // id delle mail ricevute ma non lette
        public Map<String, Long> readIds = new LinkedHashMap<>(); // id delle mail già lette
    }

    public static final class SendReceipt {
        public String fingerprint;
        public SendReceipt(String fingerprint) { this.fingerprint = fingerprint; }
    }

    public static final class ActiveSession {
        public String clientId; // identifica il client che ha effettuato il login
        public long lastActivity; // indica quando il server ha ricevuto l'ultima richiesta da quel client

        public ActiveSession(String clientId, long lastActivity) {
            this.clientId = clientId;
            this.lastActivity = lastActivity;
        }
    }

    public static final class State {
        public Map<String, Email> emails = new LinkedHashMap<>(); // archivio centrale di tutte le mail
        public Map<String, Mailbox> mailboxes = new LinkedHashMap<>(); // mailbox degli utenti
        public Map<String, SendReceipt> sendReceipts = new HashMap<>(); // richieste già elaborate per evitare doppioni
        public Map<String, ActiveSession> activeSessions = new HashMap<>();
    }
}
