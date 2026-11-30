package it.project.mailclient;

import it.project.mailclient.controller.MainController;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class ClientApplication extends Application {
    private MainController controller;
    @Override public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(ClientApplication.class.getResource(
                "/it/project/mailclient/main-view.fxml"));
        Scene scene = new Scene(loader.load());
        controller = loader.getController();
        stage.setTitle("Mail Client"); stage.setScene(scene);
        stage.setMinWidth(800); stage.setMinHeight(650); stage.show();
    }
    @Override public void stop() {
        if (controller != null) controller.close();
    }
    public static void main(String[] args) { launch(args); }
}
