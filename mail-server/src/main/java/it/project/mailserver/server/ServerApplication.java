package it.project.mailserver.server;

import it.project.mailserver.server.controller.ServerController;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class ServerApplication extends Application {
    private ServerController controller;
    @Override public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(ServerApplication.class.getResource(
                "/it/universita/maillab/server/server-view.fxml"));
        Scene scene = new Scene(loader.load());
        controller = loader.getController();
        stage.setTitle("Mail Server"); stage.setScene(scene); stage.show();
    }
    @Override public void stop() { if (controller != null) controller.close(); }
    public static void main(String[] args) { launch(args); }
}
