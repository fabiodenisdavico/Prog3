package it.project.mailclient.model;

import javafx.beans.property.*;
import javafx.collections.*;
import java.util.*;

/** Tutti i metodi sono utilizzati sul thread JavaFX. */
public final class InboxModel {
    private final StringProperty account = new SimpleStringProperty("");
    private final BooleanProperty connected = new SimpleBooleanProperty(false);
    private final ObservableList<Email> emails = FXCollections.observableArrayList();

    private final Set<String> ids = new HashSet<>();
    private String cursor = "";
    private final Set<String> unreadIds = new HashSet<>();

    public StringProperty accountProperty() { return account; }
    public BooleanProperty connectedProperty() { return connected; }
    public ObservableList<Email> emails() { return emails; }
    public String account() { return account.get(); }
    public String cursor() { return cursor; }

    public void login(String address) { account.set(address); }

    public int merge(List<Email> incoming, String nextCursor,
                     List<String> unreadEmailIds) {

        int count = 0;

        // creo un insieme temporaneo degli UUID non letti ricevuti dal server
        Set<String> pageUnreadIds = new HashSet<>(unreadEmailIds);

        for (Email email : incoming) {
            String emailId = email.id();

            if (pageUnreadIds.contains(emailId)) {
                unreadIds.add(emailId);
            } else {
                unreadIds.remove(emailId);
            }

            if (ids.add(emailId)) {
                emails.addFirst(email);
                count++;
            }
        }

        cursor = Objects.requireNonNull(nextCursor);

        return count;
    }

    public boolean isUnread(String emailId) {
        return unreadIds.contains(emailId);
    }

    public void markAsRead(String emailId) {
        unreadIds.remove(emailId);
    }

    public void remove(String id) {
        emails.removeIf(e -> e.id().equals(id));
        unreadIds.remove(id);

        // Mantengo l'ID in ids per evitare reinserimenti dovuti a risposte duplicate.
    }

    // elimino i dati dell'utente dal client (in modo da poterli vedere correttamente in caso di nuova connessione)
    public void logout() {
        account.set("");
        emails.clear();
        ids.clear();
        unreadIds.clear();
        cursor = "";
    }
}
