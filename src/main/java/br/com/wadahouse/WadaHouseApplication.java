package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import br.com.wadahouse.view.MainWindow;
import javafx.application.Application;
import javafx.stage.Stage;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

public class WadaHouseApplication extends Application {
    private ConfigurableApplicationContext context;
    private String startupFailure;

    @Override
    public void init() {
        try { context = new SpringApplicationBuilder(SpringConfiguration.class)
                .web(WebApplicationType.NONE)
                .headless(false)
                .run(getParameters().getRaw().toArray(String[]::new));
        }catch(Exception failure){
            org.slf4j.LoggerFactory.getLogger(getClass()).error("Falha ao iniciar o ambiente da instalação",failure);
            startupFailure=br.com.wadahouse.config.StartupFailure.message(failure);
        }
    }

    @Override
    public void start(Stage stage) throws Exception {
        if(startupFailure!=null){
            var root=javafx.fxml.FXMLLoader.<javafx.scene.Parent>load(getClass().getResource("/fxml/startup-check.fxml"));
            ((javafx.scene.control.Label)root.lookup("#startup-status")).setText(startupFailure);
            stage.setTitle("WadaHouse | Ambiente indisponível");stage.setScene(new javafx.scene.Scene(root,960,640));stage.show();return;
        }
        try {
            context.getBean(MainWindow.class).show(stage);
        } catch (Exception exception) {
            context.close();
            throw exception;
        }
    }

    @Override
    public void stop() {
        if (context != null) {
            context.close();
        }
    }
}
