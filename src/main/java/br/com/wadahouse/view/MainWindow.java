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
    private record Checked(br.com.wadahouse.service.InitialSetupService.State state,VisualTheme theme){}
    private final ApplicationContext context;
    private final AuthenticationService auth;

    public MainWindow(ApplicationContext context, AuthenticationService auth) {
        this.context = context;
        this.auth = auth;
    }

    public void show(Stage stage) throws IOException {
        java.util.Locale.setDefault(BrazilianDates.LOCALE);
        auth.logout();
        // Existing development/test entry points retain the synchronous login view contract.
        if(!context.getEnvironment().matchesProfiles("production")){showLogin(stage);return;}
        var root=FxmlViews.<javafx.scene.Parent>load("/fxml/startup-check.fxml",new br.com.wadahouse.controller.StartupCheckController(context.getBean(br.com.wadahouse.config.StoragePaths.class).root(),"Verificando os dados da instalação…"));
        Scene checking=new Scene(root,1180,760);stage.setScene(checking);stage.setMinWidth(960);stage.setMinHeight(640);
        context.getBean(ThemeManager.class).watch(checking);stage.setOnCloseRequest(null);stage.show();
        var setup=context.getBean(br.com.wadahouse.service.InitialSetupService.class);
        var status=(javafx.scene.control.Label)root.lookup("#startup-status");
        AsyncAction.run(root,status,()->{
            var state=setup.state();if(state==br.com.wadahouse.service.InitialSetupService.State.READY)setup.syncTheme();
            VisualTheme selected=null;
            try{selected=new AppearancePreferences(context.getBean(br.com.wadahouse.config.StoragePaths.class).config()).read();}
            catch(IOException invalidPreference){/* ThemeManager already provides a fallback and a visible settings warning. */}
            return new Checked(state,selected);
        },checked->{
            try{
                if(!stage.isShowing())return;
                var state=checked.state();if(checked.theme()!=null)context.getBean(ThemeManager.class).apply(checked.theme());
                if(state==br.com.wadahouse.service.InitialSetupService.State.NEW){
                    var controller=new br.com.wadahouse.controller.InitialSetupController(setup,auth.recovery(),()->{try{show(stage);}catch(IOException e){UserFeedback.error(root,"Não foi possível voltar ao login. Reinicie o aplicativo.");}});
                    var page=FxmlViews.<javafx.scene.Parent>load("/fxml/initial-setup.fxml",controller);
                    var scene=new Scene(page,1000,750);context.getBean(ThemeManager.class).watch(scene);stage.setScene(scene);stage.setMinWidth(700);stage.setMinHeight(500);stage.setWidth(1000);stage.setHeight(750);WindowPlacement.center(stage,null);stage.setTitle("WadaHouse | Configuração inicial");stage.setOnCloseRequest(e->{if(!controller.requestClose())e.consume();});
                }else if(state==br.com.wadahouse.service.InitialSetupService.State.RECOVERY_REQUIRED){status.setText("A instalação existente não possui administrador válido. Preserve o banco e a chave biométrica e solicite recuperação autorizada ao suporte. A configuração inicial está bloqueada.");}
                else showLogin(stage);
            }catch(IOException e){UserFeedback.error(root,"Não foi possível abrir a tela de acesso. Reinicie o aplicativo.");}
        },failure->status.setText(UserFeedback.description(failure)));
    }

    private void showLogin(Stage stage) throws IOException {
        Scene scene = new Scene(LoginView.create(auth, () -> openPanel(stage)), 1180, 760);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/css/base.css")).toExternalForm());
        stage.setTitle("WadaHouse | Acesso à Academia");
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        context.getBean(ThemeManager.class).watch(scene);
        stage.setScene(scene);
        stage.setOnCloseRequest(null);
        stage.setOnHidden(event -> auth.logout());
        stage.setMaximized(false);stage.setWidth(1000);stage.setHeight(750);stage.show();WindowPlacement.center(stage,null);
    }

    private void openPanel(Stage stage) {
        try {
            showPanel(stage);
        } catch (IOException exception) {
            auth.logout();
            new br.com.wadahouse.view.AppDialog(javafx.scene.control.Alert.AlertType.ERROR,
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
