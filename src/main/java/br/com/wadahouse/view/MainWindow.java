package br.com.wadahouse.view;

import java.io.IOException;
import java.util.Objects;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import br.com.wadahouse.service.AuthenticationService;

@Component
public class MainWindow {
    private final ApplicationContext context;
    private final AuthenticationService auth;

    public MainWindow(ApplicationContext context, AuthenticationService auth) {
        this.context = context;
        this.auth = auth;
    }

    public void show(Stage stage) throws IOException {
        auth.logout();
        Scene scene = new Scene(LoginView.create(auth, () -> openPanel(stage)), 1180, 760);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/css/base.css")).toExternalForm());
        stage.setTitle("WadaHouse | Acesso à Academia");
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        context.getBean(ThemeManager.class).watch(scene);
        stage.setScene(scene);
        stage.setOnCloseRequest(null);
        stage.setOnHidden(event -> auth.logout());
        stage.show();
    }

    private void openPanel(Stage stage) {
        try {
            showPanel(stage);
        } catch (IOException exception) {
            auth.logout();
            new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                    "Não foi possível abrir o painel. Reinicie a aplicação.").showAndWait();
        }
    }

    private void showPanel(Stage stage) throws IOException {
        auth.requireUser();
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main-window.fxml"));
        loader.setControllerFactory(context::getBean);
        Scene scene = new Scene(loader.load(), 1180, 760);
        br.com.wadahouse.controller.MainController controller = loader.getController();
        controller.setLogoutAction(() -> {
            try {
                show(stage);
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        });
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/css/base.css")).toExternalForm());
        stage.setTitle("WadaHouse | Gestão da Academia");
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        context.getBean(ThemeManager.class).watch(scene);
        stage.setScene(scene);
        stage.setOnCloseRequest(event->{event.consume();controller.requestClose(stage::hide);});
        stage.show();
    }
}
