package it.project.mailserver.server.repository;


import com.google.gson.*;
import it.project.mailserver.server.model.ServerModels.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.security.*;
import java.util.*;

/** Repository dimostrativo: un lock globale protegge stato e file. */
public final class MailStore {
    private final Path file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private State state;
    private static final long SESSION_TIMEOUT_MILLIS = 15_000L; // tempo di inattività prima che un altro client possa accedere

    public MailStore(Path file, List<String> accounts) throws IOException {
        this.file = file.toAbsolutePath();
        Files.createDirectories(this.file.getParent());

        if (Files.exists(this.file)) {
            try (Reader r = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
                state = gson.fromJson(r, State.class);

                // controllo se i vari archivi sono vuoti
                if (state == null ||
                        state.emails == null ||
                        state.mailboxes == null ||
                        state.sendReceipts == null ||
                        state.activeSessions == null) {
                    throw new IOException("Archivio vuoto o non valido");
                }

                // controllo che le due mappe siano presenti per ogni mailbox
                for (Mailbox box : state.mailboxes.values()) {
                    if (box == null || box.unreadIds == null || box.readIds == null) {
                        throw new IOException("Mailbox non valida");
                    }
                }

            } catch (JsonParseException e) {
                throw new IOException("Archivio JSON non valido", e);
            }
        }
        else {
            state = new State();

            for (String account : accounts) {
                state.mailboxes.put(account, new Mailbox());
            }

            persist(state);
        }
    }
    private void persist(State candidate) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), "mail-state-", ".tmp");
        try {
            try (Writer out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                gson.toJson(candidate, out);
            }
            // non sostituisce lo stato in memoria se non è possibile salvare atomicamente.
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
    private State copy() { return gson.fromJson(gson.toJson(state), State.class); }
    private static String fingerprint(Request r) {
        try {
            byte[] data = new Gson().toJson(Arrays.asList(r.account(), r.recipients(),
                    r.subject(), r.body())).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public synchronized Response execute(Request r) throws IOException {
        if (r == null || r.operation() == null) {
            return Response.error("INVALID_REQUEST", "Richiesta non valida");
        }

        if (r.account() == null || !state.mailboxes.containsKey(r.account())) {
            return Response.error("UNKNOWN_ACCOUNT", "Account inesistente");
        }

        if ("AUTH".equals(r.operation())) {
            return authenticate(r);
        }

        if ("LOGOUT".equals(r.operation())) {
            return logout(r);
        }

        Response sessionError = refreshSession(r);

        if (sessionError != null) {
            return sessionError;
        }

        return switch (r.operation()) {
            case "FETCH_NEW" -> fetch(r);
            case "SEND" -> send(r);
            case "DELETE" -> delete(r);
            case "MARK_READ" -> markRead(r);
            default -> Response.error("UNKNOWN_OPERATION", "Operazione sconosciuta");
        };
    }

    private Response fetch(Request r) {

        long cursor;
        try {
            String cursorValue = r.cursor();

            if (cursorValue == null || cursorValue.isBlank()) {
                cursor = 0;
            } else {
                cursor = Long.parseLong(cursorValue);
            }

        } catch (NumberFormatException e) {
            return Response.error("INVALID_CURSOR", "Cursore non valido");
        }

        Mailbox box = state.mailboxes.get(r.account());

        if (cursor < 0 || cursor >= box.nextSequence)
            return Response.error("INVALID_CURSOR", "Cursore fuori intervallo");

        int limit = Math.max(1, Math.min(r.limit(), 100));

        // recupera gli UUID e le sequenze di entrambe le mappe
        List<Map.Entry<String, Long>> emailSequences = new ArrayList<>();

        emailSequences.addAll(box.unreadIds.entrySet());
        emailSequences.addAll(box.readIds.entrySet());

        // ordina le email in base alla sequenza di consegna
        emailSequences.sort(Map.Entry.comparingByValue());

        List<Email> result = new ArrayList<>();
        List<String> unreadEmailIds = new ArrayList<>();

        long next = cursor;
        boolean more = false;

        for (Map.Entry<String, Long> emailSequence : emailSequences) {

            long sequence = emailSequence.getValue();

            if (sequence <= cursor)
                continue;

            if (result.size() >= limit) {
                more = true;
                break;
            }

            // recupero l'oggetto Email dall'archivio centrale
            Email email = state.emails.get(emailSequence.getKey());

            if (email == null) {
                return Response.error(
                        "INCONSISTENT_STATE",
                        "Email referenziata dalla mailbox non presente nell'archivio centrale"
                );
            }

            result.add(email);

            // se l'email appartiene a unreadIds, recupero il suo UUID
            if (box.unreadIds.containsKey(emailSequence.getKey())) {
                unreadEmailIds.add(emailSequence.getKey());
            }

            next = sequence;
        }

        return new Response(true, "OK", "", result, Long.toString(next), more, unreadEmailIds);
    }

    private Response send(Request r) throws IOException {
        if (r.recipients() == null || r.recipients().isEmpty() || r.recipients().size() > 100 ||
                r.requestId() == null || r.requestId().isBlank() || r.requestId().length() > 100 ||
                r.subject() == null || r.body() == null)
            return Response.error("INVALID_REQUEST", "Messaggio incompleto o troppi destinatari");
        LinkedHashSet<String> recipients = new LinkedHashSet<>(r.recipients());
        for (String recipient : recipients)
            if (recipient == null || !state.mailboxes.containsKey(recipient))
                return Response.error("UNKNOWN_RECIPIENT", "Destinatario inesistente: " + recipient);
        String key = r.account() + "\n" + r.requestId();
        String hash = fingerprint(r);
        SendReceipt existing = state.sendReceipts.get(key);
        if (existing != null) return existing.fingerprint.equals(hash)
                ? Response.success("Messaggio già consegnato")
                : Response.error("REQUEST_ID_CONFLICT", "Identificativo di invio già utilizzato");

        State updated = copy();

        Email email = new Email(
                UUID.randomUUID().toString(),
                r.account(),
                List.copyOf(recipients),
                r.subject(),
                r.body(),
                Instant.now().toString()
        );

        // Inseriamo l'email una sola volta nell'archivio centrale
        updated.emails.put(email.id(), email);

        // Registriamo la consegna nella mailbox di ogni destinatario
        for (String recipient : recipients) {

            Mailbox box = updated.mailboxes.get(recipient);
            long sequence = box.nextSequence++;
            box.unreadIds.put(email.id(), sequence);
        }


        updated.sendReceipts.put(key, new SendReceipt(hash));
        persist(updated); state = updated;
        return Response.success("Messaggio consegnato");
    }
    private Response delete(Request r) throws IOException {

        if (r.emailId() == null || r.emailId().isBlank()) {
            return Response.error("INVALID_REQUEST", "ID messaggio mancante");
        }

        State updated = copy();

        Mailbox mailbox = updated.mailboxes.get(r.account());
        String emailId = r.emailId();

        // rimuovo l'UUID dalla cartella in cui è presente
        boolean removed = mailbox.unreadIds.remove(emailId) != null;

        if (!removed) {
            removed = mailbox.readIds.remove(emailId) != null;
        }

        // Se l'email non era presente nella mailbox, non dobbiamo fare nulla
        if (!removed) {
            return Response.success("Messaggio eliminato o già assente");
        }

        // controllo se altri utenti possiedono ancora un riferimento all'email
        boolean stillReferenced = false;

        for (Mailbox box : updated.mailboxes.values()) {

            if (box.unreadIds.containsKey(emailId) ||
                    box.readIds.containsKey(emailId)) {

                stillReferenced = true;
                break;
            }
        }

        // se non esistono più riferimenti, elimino l'email dall'archivio centrale
        if (!stillReferenced) {
            updated.emails.remove(emailId);
        }

        persist(updated);
        state = updated;

        String message = stillReferenced
                ? "Messaggio eliminato dalla casella"
                : "Messaggio eliminato dalla casella e rimosso dall'archivio centrale";

        return Response.success(message);
    }

    private Response markRead(Request r) throws IOException {

        if (r.emailId() == null || r.emailId().isBlank()) {
            return Response.error("INVALID_REQUEST", "ID messaggio mancante");
        }

        State updated = copy();

        Mailbox mailbox = updated.mailboxes.get(r.account());
        String emailId = r.emailId();

        // controllo se l'email è già stata letta
        if (mailbox.readIds.containsKey(emailId)) {
            return Response.success("Messaggio già letto");
        }

        // recupero la sequenza dell'email da unreadIds
        Long sequence = mailbox.unreadIds.get(emailId);

        // se non è presente, l'email non appartiene alla casella unreadIds dell'utente
        if (sequence == null) {
            return Response.error("EMAIL_NOT_FOUND", "Messaggio non presente nella casella");
        }

        // verifico che l'email esista nell'archivio centrale
        if (!updated.emails.containsKey(emailId)) {
            return Response.error("INCONSISTENT_STATE", "Email non presente nell'archivio centrale");
        }

        // sposto l'UUID da unreadIds a readIds
        mailbox.unreadIds.remove(emailId);
        mailbox.readIds.put(emailId, sequence);

        persist(updated);
        state = updated;

        return Response.success("Messaggio contrassegnato come letto");
    }

    private Response authenticate(Request r) throws IOException {
        if (r.clientId() == null || r.clientId().isBlank()) {
            return Response.error("INVALID_SESSION", "Identificativo client mancante");
        }

        long now = System.currentTimeMillis();

        ActiveSession current = state.activeSessions.get(r.account());

        if (current != null
                && !Objects.equals(current.clientId, r.clientId())
                && now - current.lastActivity < SESSION_TIMEOUT_MILLIS) {

            return Response.error(
                    "ACCOUNT_ALREADY_IN_USE",
                    "Account già connesso da un altro client"
            );
        }

        State updated = copy();

        updated.activeSessions.put(
                r.account(),
                new ActiveSession(r.clientId(), now)
        );

        persist(updated);
        state = updated;

        return Response.success("Accesso consentito");
    }

    private Response logout(Request r) throws IOException {
        ActiveSession current = state.activeSessions.get(r.account());

        if (current == null || !Objects.equals(current.clientId, r.clientId())) {
            return Response.error("INVALID_SESSION", "Sessione non valida");
        }

        State updated = copy();
        updated.activeSessions.remove(r.account());

        persist(updated);
        state = updated;

        return Response.success("Disconnessione effettuata");
    }

    private Response refreshSession(Request r) throws IOException {
        if (r.clientId() == null || r.clientId().isBlank()) {
            return Response.error("INVALID_SESSION", "Identificativo client mancante");
        }

        ActiveSession current = state.activeSessions.get(r.account());

        if (current == null || !Objects.equals(current.clientId, r.clientId())) {
            return Response.error(
                    "INVALID_SESSION",
                    "Sessione non valida o scaduta"
            );
        }

        long now = System.currentTimeMillis();

        // controllo se sono trascorsi almeno 15 secondi dall'ultima attività.
        if (now - current.lastActivity >= SESSION_TIMEOUT_MILLIS) {
            State updated = copy();
            updated.activeSessions.remove(r.account());

            persist(updated);
            state = updated;

            return Response.error(
                    "INVALID_SESSION",
                    "Sessione scaduta. Effettuare nuovamente l'accesso."
            );
        }

        // aggiorno l'attività della sessione ancora valida.
        State updated = copy();
        ActiveSession session = updated.activeSessions.get(r.account());
        session.lastActivity = now;

        persist(updated);
        state = updated;

        return null;
    }

}
