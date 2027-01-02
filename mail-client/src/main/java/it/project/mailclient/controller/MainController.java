package it.project.mailclient.controller;

import it.project.mailclient.model.*;
import it.project.mailclient.network.ServerConnection;
import it.project.mailclient.service.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class MainController {
    @FXML private VBox loginPane, inboxPane, composePane;
    @FXML private TextField accountField, recipientsField, subjectField;
    @FXML private TextArea detailArea, bodyArea;
    @FXML private ListView<Email> emailList;
    @FXML private Label connectionLabel, messageLabel, accountLabel;
    @FXML private Button loginButton, sendButton, deleteButton, cancelButton, logoutButton;


    private final InboxModel model = new InboxModel();
    private ClientService service;
    private String pendingRequestId;
    private String pendingPayload;
    private final Set<String> pendingReadIds = new HashSet<>();

    @FXML private void initialize() {
        service = new ClientService(model, new ServerConnection(
                System.getProperty("mail.host", "127.0.0.1"),
                Integer.getInteger("mail.port", 4445)), this::error,
                count -> {
                    info("Ricevuti " + count + " nuovi messaggi.");
                    Alert notification = new Alert(Alert.AlertType.INFORMATION,
                            "Hai ricevuto " + count + " nuovi messaggi.", ButtonType.OK);
                    notification.setHeaderText("Nuova posta"); notification.show();
                });
        emailList.setItems(model.emails());

        // per le mail ancora da leggere
        emailList.setCellFactory(list -> new ListCell<Email>() {
            @Override
            protected void updateItem(Email email, boolean empty) {
                super.updateItem(email, empty);

                if (empty || email == null) {
                    setText(null);
                    setGraphic(null);
                    setStyle("");
                } else {
                    setText(email.toString());

                    if (model.isUnread(email.id())) {
                        setStyle("-fx-font-weight: bold;"); // mette in grassetto la mail selezionata
                    } else {
                        setStyle("");
                    }
                }
            }
        });

        accountLabel.textProperty().bind(model.accountProperty());

        connectionLabel.textProperty().bind(
                javafx.beans.binding.Bindings.when(model.accountProperty().isEmpty())
                        .then("")
                        .otherwise(
                                javafx.beans.binding.Bindings.when(model.connectedProperty())
                                        .then("Connesso")
                                        .otherwise("Non connesso")
                        )
        );

        model.connectedProperty().addListener((obs, wasConnected, isConnected) -> {
            if (!wasConnected && isConnected && !model.account().isEmpty()) {
                info("Connessione ripristinata.");
            }
        });

        emailList.getSelectionModel().selectedItemProperty().addListener((o, old, email) -> {
            detailArea.setText(email == null ? "" : "Da: " + email.sender()
                    + "\nA: " + String.join(", ", email.recipients())
                    + "\nData: " + formatDate(email.sentAt()) + "\nOggetto: " + email.subject()
                    + "\n\n" + email.body());

            // modifica stato di lettura mail
            if (email != null
                    && model.isUnread(email.id())
                    && pendingReadIds.add(email.id())) {

                service.markRead(email.id(), () -> {
                    pendingReadIds.remove(email.id());
                    emailList.refresh();
                });
            }
        });

        show(loginPane, true); show(inboxPane, false); show(composePane, false);
    }
    private void show(Pane pane, boolean visible) {
        pane.setVisible(visible); pane.setManaged(visible);
    }
    private void error(String message) {
        messageLabel.setText(message);
        messageLabel.setStyle("-fx-text-fill: #c62828;");
    }

    private void info(String message) {
        messageLabel.setText(message);
        messageLabel.setStyle("");
    }

    @FXML private void login() {
        try {
            String account = EmailAddressValidator.validate(accountField.getText());
            loginButton.setDisable(true);
            service.login(account, () -> {
                show(loginPane, false); show(inboxPane, true);
                info("Accesso effettuato.");
            }, () -> loginButton.setDisable(false));
        } catch (IllegalArgumentException e) { error(e.getMessage()); }
    }

    // logout della parte grafica
    @FXML private void logout() {
        logoutButton.setDisable(true);
        inboxPane.setDisable(true);
        composePane.setDisable(true);

        service.logout(() -> {
            // Pulizia delle informazioni locali
            emailList.getSelectionModel().clearSelection();
            detailArea.clear();
            pendingReadIds.clear();

            pendingRequestId = null;
            pendingPayload = null;

            accountField.clear();
            recipientsField.clear();
            subjectField.clear();
            bodyArea.clear();

            // Ritorno alla schermata iniziale
            show(composePane, false);
            show(inboxPane, false);
            show(loginPane, true);

            info("Disconnessione effettuata.");

        }, () -> {
            logoutButton.setDisable(false);
            inboxPane.setDisable(false);
            composePane.setDisable(false);
        });
    }

    private Email selected() {
        Email email = emailList.getSelectionModel().getSelectedItem();
        if (email == null) error("Seleziona prima un messaggio.");
        return email;
    }
    private void compose(String recipients, String subject, String body) {
        recipientsField.setText(recipients); subjectField.setText(subject); bodyArea.setText(body);
        pendingRequestId = null; pendingPayload = null;
        show(composePane, true);
    }
    @FXML private void newEmail() { compose("", "", ""); }
    private String prefix(String subject, String prefix) {
        return subject.regionMatches(true, 0, prefix, 0, prefix.length())
                ? subject : prefix + " " + subject;
    }
    private String quote(Email email) {
        return "\n\n--- Messaggio originale ---\nDa: " + email.sender()
                + "\nA: " + String.join(", ", email.recipients())
                + "\nData: " + formatDate(email.sentAt()) + "\nOggetto: " + email.subject()
                + "\n\n" + email.body();
    }
    @FXML private void reply() {
        Email email = selected();
        if (email != null) compose(email.sender(), prefix(email.subject(), "Re:"), quote(email));
    }
    @FXML private void replyAll() {
        Email email = selected();
        if (email == null) return;
        // Specifica del laboratorio: tutti i destinatari originali, incluso il mittente.
        Set<String> recipients = new LinkedHashSet<>();
        recipients.add(email.sender()); recipients.addAll(email.recipients());
        compose(String.join(", ", recipients), prefix(email.subject(), "Re:"), quote(email));
    }
    @FXML private void forward() {
        Email email = selected();
        if (email != null) compose("", prefix(email.subject(), "Fwd:"), quote(email));
    }
    @FXML private void cancelCompose() { show(composePane, false); }

    @FXML private void send() {
        try {
            List<String> recipients = EmailAddressValidator.recipients(recipientsField.getText());
            String subject = subjectField.getText(), body = bodyArea.getText();
            String payload = recipients.toString() + "\u0000" + subject + "\u0000" + body;
            if (!payload.equals(pendingPayload)) {
                pendingPayload = payload; pendingRequestId = UUID.randomUUID().toString();
            }
            // Riutilizza la chiave per un nuovo tentativo identico dopo un timeout.
            sendButton.setDisable(true); cancelButton.setDisable(true);
            service.send(recipients, subject, body, pendingRequestId, () -> {
                show(composePane, false);
                info("Messaggio inviato.");
            }, () -> { sendButton.setDisable(false); cancelButton.setDisable(false); });
        } catch (IllegalArgumentException e) { error(e.getMessage()); }
    }
    @FXML private void delete() {
        Email email = selected(); if (email == null) return;
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Eliminare il messaggio dalla tua casella?", ButtonType.OK, ButtonType.CANCEL);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        deleteButton.setDisable(true);
        service.delete(email.id(), () -> deleteButton.setDisable(false));
    }
    public void close() { service.close(); }

    private String formatDate(String sentAt) {
        return Instant.parse(sentAt)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"));
    }
}
