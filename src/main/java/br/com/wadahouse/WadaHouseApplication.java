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
            String configured=System.getProperty("wadahouse.data-dir",System.getenv().getOrDefault("WADAHOUSE_DATA_DIR",java.nio.file.Path.of(System.getenv().getOrDefault("ProgramData","C:\\ProgramData"),"WadaHouse").toString()));
            for(String arg:getParameters().getRaw())if(arg.startsWith("--wadahouse.data-dir="))configured=arg.substring("--wadahouse.data-dir=".length());
            br.com.wadahouse.view.ThemeManager.initializeStandalone(java.nio.file.Path.of(configured).resolve("config"));
            var root=br.com.wadahouse.view.FxmlViews.<javafx.scene.Parent>load("/fxml/startup-check.fxml",new br.com.wadahouse.controller.StartupCheckController(java.nio.file.Path.of(configured),startupFailure));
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
