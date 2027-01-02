package it.project.mailserver.server.controller;

import it.project.mailserver.server.network.SocketServer;
import it.project.mailserver.server.repository.MailStore;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class ServerController {
    @FXML private ListView<String> logList;
    @FXML private Label statusLabel;
    private SocketServer server;

    // checkbox per il filtro dei log
    @FXML private CheckBox showConnectionLogsCheckBox;
    @FXML private CheckBox showMailSentCheckBox;
    @FXML private CheckBox showMailReceivedCheckBox;
    @FXML private CheckBox showMarkReadCheckBox;

    private final ObservableList<String> allLogs =
            FXCollections.observableArrayList();

    private FilteredList<String> filteredLogs;

    private enum LogType {
        CONNECTION,
        SEND,
        RECEIVE,
        ERROR,
        OTHER,
        MARK_READ
    }

    /**
     * Metodo per la classificazione dei log
     * @param message, messaggio per da controllare per categorizzare il log
     * @return tipo di log di classe enum
     */
    private LogType identifyLogType(String message) {

        if (message.contains("Connessione aperta:") ||
                message.contains("Connessione chiusa:")) {
            return LogType.CONNECTION;
        }

        if (message.contains("Errore") ||
                message.contains("Connessione rifiutata:") ||
                (message.contains("esito=") && !message.contains("esito=OK"))) {
            return LogType.ERROR;
        }

        if (message.contains("AUTH") || message.contains("LOGOUT")) {
            return LogType.CONNECTION;
        }

        if (message.contains("SEND account=")) {
            return LogType.SEND;
        }

        if (message.contains("FETCH_NEW account=")) {
            return LogType.RECEIVE;
        }

        if (message.contains("MARK_READ account=")) {
            return LogType.MARK_READ;
        }

        return LogType.OTHER;
    }

    // controllo quali log visualizzare
    private boolean isLogVisible(String message) {

        return switch (identifyLogType(message)) {

            case CONNECTION -> showConnectionLogsCheckBox.isSelected();
            case SEND -> showMailSentCheckBox.isSelected();
            case RECEIVE -> showMailReceivedCheckBox.isSelected();
            case MARK_READ ->  showMarkReadCheckBox.isSelected();
            case ERROR, OTHER -> true;
        };
    }

    @FXML private void initialize() {

        filteredLogs = new FilteredList<>(allLogs, this::isLogVisible);
        logList.setItems(filteredLogs);

        try {
            MailStore store = new MailStore(Path.of("data", "mail-state.json"),
                    List.of("alice@example.com", "bob@example.com", "carol@example.com"));

            server = new SocketServer(store, this::log);
            server.start("127.0.0.1", 4445);
            statusLabel.setText("In ascolto su 127.0.0.1:4445");
        } catch (Exception e) {
            if (server != null) server.close();
            statusLabel.setText("Server non avviato");
            log("Errore di avvio: " + e.getMessage());
        }
    }

    @FXML
    private void applyLogFilter() {
        filteredLogs.setPredicate(this::isLogVisible);
    }

    private void log(String message) {

        Platform.runLater(() -> {

            String timestamp = LocalDateTime.now()
                    .format(DateTimeFormatter.ofPattern("HH:mm:ss"));

            allLogs.add(timestamp + "  " + message);

            if (allLogs.size() > 2000) {
                allLogs.remove(0);
            }

            if (!filteredLogs.isEmpty()) {
                logList.scrollTo(filteredLogs.size() - 1);
            }
        });
    }

    public void close() { if (server != null) server.close(); }
}

