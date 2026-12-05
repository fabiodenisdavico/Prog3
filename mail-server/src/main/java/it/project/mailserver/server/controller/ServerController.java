package it.project.mailserver.server.controller;

import it.project.mailserver.server.network.SocketServer;
import it.project.mailserver.server.repository.MailStore;
import javafx.application.Platform;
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
    @FXML private void initialize() {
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
    private void log(String message) {
        Platform.runLater(() -> {
            logList.getItems().add(LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "  " + message);
            if (logList.getItems().size() > 2000) logList.getItems().remove(0);
            logList.scrollTo(logList.getItems().size() - 1);
        });
    }
    public void close() { if (server != null) server.close(); }
}

