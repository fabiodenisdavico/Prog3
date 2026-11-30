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
    public StringProperty accountProperty() { return account; }
    public BooleanProperty connectedProperty() { return connected; }
    public ObservableList<Email> emails() { return emails; }
    public String account() { return account.get(); }
    public String cursor() { return cursor; }
    public void login(String address) { account.set(address); }
    public int merge(List<Email> incoming, String nextCursor) {
        int count = 0;
        for (Email email : incoming) {
            if (ids.add(email.id())) { emails.add(0, email); count++; }
        }
        cursor = Objects.requireNonNull(nextCursor);
        return count;
    }
    public void remove(String id) {
        emails.removeIf(e -> e.id().equals(id));
        // Mantieni l'ID per evitare reinserimenti dovuti a risposte duplicate.
    }
}
