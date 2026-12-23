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

    @FXML private CheckBox showConnectionLogsCheckBox;
    @FXML private CheckBox showMailSentCheckBox;

    private final ObservableList<String> allLogs =
            FXCollections.observableArrayList();

    private FilteredList<String> filteredLogs;

    private enum LogType {
        CONNECTION,
        SEND,
        RECEIVE,
        ERROR,
        OTHER
    }

    @FXML private void initialize() {
        try {
            MailStore store = new MailStore(Path.of("data", "mail-state.json"),
                    List.of("alice@example.com", "bob@example.com", "carol@example.com"));
            server = new SocketServer(store, this::log);

            filteredLogs = new FilteredList<>(allLogs, message -> true);
            logList.setItems(filteredLogs);

            server.start("127.0.0.1", 4445);
            statusLabel.setText("In ascolto su 127.0.0.1:4445");
        } catch (Exception e) {
            if (server != null) server.close();
            statusLabel.setText("Server non avviato");
            log("Errore di avvio: " + e.getMessage());
        }
    }

    /**
     * Questo metodo serve ad attivare i vari filtri che sono prestenti nella schermata dei log del server
     */
    @FXML
    private void applyLogFilter() {

        filteredLogs.setPredicate(this::isLogVisible);
    }

    /**
     * Questo metodo riconosce il tipo di messaggio
     * @param message
     * @return ENUM del tipo di log
     */
    private LogType identifyLogType(String message) {

        if (message.contains("Connessione aperta:") ||
                message.contains("Connessione chiusa:")) {
            return LogType.CONNECTION;
        }

        if (message.contains("Errore") ||
                message.contains("rifiutata") ||
                (message.contains(" esito: ") && !message.contains(" esito: OK"))) {
            return LogType.ERROR;
        }

        if (message.contains("SEND")) {
            return LogType.SEND;
        }

        if (message.contains("FETCH_NEW")) {
            return LogType.RECEIVE;
        }

        return LogType.OTHER;
    }

    /**
     * Questo metodo definisce quale log mostrare a seconda della checkbox selezionata
     * @param message
     * @return
     */
    private boolean isLogVisible(String message) {

        return switch (identifyLogType(message)) {

            case CONNECTION -> showConnectionLogsCheckBox.isSelected();
            case RECEIVE ->  showMailSentCheckBox.isSelected();
            case SEND, ERROR, OTHER -> true;

        };
    }


    private void log(String message) {
        Platform.runLater(() -> {
            allLogs.add(LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "  " + message);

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

