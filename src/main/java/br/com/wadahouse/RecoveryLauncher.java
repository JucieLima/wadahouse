package br.com.wadahouse;

import br.com.wadahouse.controller.RecoveryController;
import br.com.wadahouse.view.*;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;
import java.nio.file.*;

/** Standalone private-runtime recovery UI. No Spring, database provisioning or biometric reader. */
public final class RecoveryLauncher {
    public static void main(String[] args){Application.launch(RecoveryApplication.class,args);}
    public static final class RecoveryApplication extends Application {
        @Override public void start(Stage stage){
            Path root=Path.of(System.getenv().getOrDefault("ProgramData","C:\\ProgramData"),"WadaHouse");Path backup=null;var args=getParameters().getRaw();
            for(int i=0;i+1<args.size();i++){if(args.get(i).equals("--data-dir"))root=Path.of(args.get(++i));else if(args.get(i).equals("--backup")&&!args.get(i+1).isBlank())backup=Path.of(args.get(++i));}
            ThemeManager.initializeStandalone(root.resolve("config"));
            var controller=new RecoveryController(root,backup);var content=FxmlViews.<javafx.scene.Parent>load("/fxml/recovery-assistant.fxml",controller);
            stage.setTitle("WadaHouse | Recuperação assistida");stage.setScene(new Scene(content,860,700));stage.setMinWidth(600);stage.setMinHeight(450);
            stage.setOnCloseRequest(e->{if(!controller.canClose())e.consume();});stage.setOnHidden(e->controller.dispose());stage.show();
        }
    }
}
