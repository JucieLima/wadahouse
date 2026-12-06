package br.com.wadahouse;

import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.setupUiTest",matches="true")
class InitialSetupUiTest {
    @TempDir Path directory;
    Stage stage;
    @Test void firstUseBothThemesLayoutsAndOfflineRecovery() throws Exception {
        String previous=System.getProperty("wadahouse.biometric.key-file");System.setProperty("wadahouse.biometric.key-file","");
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        try(var context=ProductionSetupRecoveryTest.start(directory)){
            fx(()->{stage=new Stage();context.getBean(MainWindow.class).show(stage);return null;});await(()->node("setup-academy")!=null);
            for(var theme:VisualTheme.values())for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);combo("setup-theme").setValue(theme);css();
                    assertThat(node("setup-academy").getBoundsInParent().getWidth()).isGreaterThan(400);
                    var button=node("setup-next");var bounds=button.localToScene(button.getBoundsInLocal());assertThat(bounds.getMaxY()).isLessThanOrEqualTo(stage.getScene().getHeight());
                    assertThat(((javafx.scene.layout.Region)button).getHeight()).isCloseTo(54,within(1.0));button.requestFocus();assertThat(button.isFocused()).isTrue();return null;});
                if(size[0]==1366)fx(()->{snapshot("setup-"+theme.name());return null;});
            }
            fx(()->{stage.setWidth(1366);stage.setHeight(768);fill("setup-academy","Academia do teste de primeiro uso");combo("setup-theme").setValue(VisualTheme.ORIGINAL);click("setup-next");return null;});
            for(var theme:VisualTheme.values())for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080}))fx(()->{
                combo("setup-theme").setValue(theme);stage.setWidth(size[0]);stage.setHeight(size[1]);css();
                var scroll=(ScrollPane)stage.getScene().lookup(".scroll-pane");scroll.setVvalue(1);css();
                var viewport=scroll.lookup(".viewport").localToScene(scroll.lookup(".viewport").getBoundsInLocal());
                var last=node("setup-confirmation").localToScene(node("setup-confirmation").getBoundsInLocal());assertThat(viewport.contains(last)).isTrue();
                node("setup-confirmation").requestFocus();assertThat(node("setup-confirmation").isFocused()).isTrue();return null;
            });
            fx(()->{ThemeManager.current().apply(VisualTheme.ORIGINAL);stage.setWidth(1366);stage.setHeight(768);fill("setup-name","Administrador de teste");fill("setup-username","admin.local");fill("setup-password",ProductionSetupRecoveryTest.PASSWORD);fill("setup-confirmation",ProductionSetupRecoveryTest.PASSWORD);click("setup-next");return null;});
            await(()->node("recovery-issued-code")!=null&&!((TextField)node("recovery-issued-code")).getText().isBlank());
            String code=fx(()->((TextField)node("recovery-issued-code")).getText());
            fx(()->{((Button)node("previous")).fire();click("setup-next");return null;});
            await(()->node("recovery-issued-code")!=null&&node("codePage").isVisible());
            fx(()->{assertThat(((TextField)node("recovery-issued-code")).getText()).isEqualTo(code);assertThat(node("setup-finish").isDisabled()).isTrue();return null;});
            for(var theme:VisualTheme.values())for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080}))fx(()->{
                combo("setup-theme").setValue(theme);stage.setWidth(size[0]);stage.setHeight(size[1]);css();var scroll=(ScrollPane)stage.getScene().lookup(".scroll-pane");scroll.setVvalue(0);css();
                if(size[0]==1366)snapshot("setup-review-top-"+theme.name());scroll.setVvalue(1);css();if(size[0]==1366)snapshot("setup-review-bottom-"+theme.name());
                node("recovery-code-stored").requestFocus();assertThat(node("recovery-code-stored").isFocused()).isTrue();return null;
            });
            fx(()->{((CheckBox)node("recovery-code-stored")).setSelected(true);click("setup-finish");return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w.getScene()!=null&&w.getScene().getRoot() instanceof DialogPane));
            fx(()->{for(var w:List.copyOf(Window.getWindows()))if(w.getScene()!=null&&w.getScene().getRoot() instanceof DialogPane d)((Button)d.lookupButton(ButtonType.OK)).fire();return null;});
            await(()->node("login-recovery")!=null);fx(()->{((Hyperlink)node("login-recovery")).fire();return null;});
            await(()->dialog()!=null);
            fx(()->{fillDialog("recovery-username","admin.local");fillDialog("recovery-input",code);clickDialog("recovery-next");return null;});
            await(()->!((TextField)dialog().lookup("#recovery-issued-code")).getText().isBlank());
            fx(()->{assertThat(((Label)dialog().lookup("#title")).getText()).contains("@admin.local");return null;});
            fx(()->{fillDialog("recovery-new-password",ProductionSetupRecoveryTest.NEXT);fillDialog("recovery-confirm-password",ProductionSetupRecoveryTest.NEXT);((CheckBox)dialog().lookup("#recovery-code-stored")).setSelected(true);clickDialog("recovery-finish");return null;});
            await(()->((Label)dialog().lookup("#recovery-message")).getText().contains("Senha redefinida"));
            fx(()->{clickDialog("recovery-cancel");fill("login-username","admin.local");fill("login-password",ProductionSetupRecoveryTest.NEXT);click("login-submit");return null;});
            await(()->node("nav-account")!=null);fx(()->{click("nav-account");return null;});await(()->node("account-tabs")!=null&&!node("account-tabs").isDisabled());
            fx(()->{((TabPane)node("account-tabs")).getSelectionModel().select(1);click("account-recovery-code");return null;});await(()->dialog()!=null);
            fx(()->{fillDialog("recovery-current-password",ProductionSetupRecoveryTest.NEXT);clickDialog("recovery-next");return null;});
            await(()->!((TextField)dialog().lookup("#recovery-issued-code")).getText().isBlank());
            fx(()->{((CheckBox)dialog().lookup("#recovery-code-stored")).setSelected(true);clickDialog("recovery-finish");return null;});
            await(()->((Label)dialog().lookup("#recovery-message")).getText().contains("Novo código salvo"));
            fx(()->{clickDialog("recovery-cancel");stage.hide();return null;});
        }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();if(previous==null)System.clearProperty("wadahouse.biometric.key-file");else System.setProperty("wadahouse.biometric.key-file",previous);}
    }
    Node node(String id){return stage.getScene().lookup("#"+id);}
    Parent dialog(){return Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene()!=null).map(w->w.getScene().getRoot()).filter(r->r.getId()!=null&&r.getId().equals("access-recovery-root")).findFirst().orElse(null);}
    @SuppressWarnings("unchecked") ComboBox<VisualTheme> combo(String id){return (ComboBox<VisualTheme>)node(id);}
    void fill(String id,String value){((TextInputControl)node(id)).setText(value);}
    void fillDialog(String id,String value){((TextInputControl)dialog().lookup("#"+id)).setText(value);}
    void click(String id){((ButtonBase)node(id)).fire();}
    void clickDialog(String id){((ButtonBase)dialog().lookup("#"+id)).fire();}
    void css(){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();}
    void snapshot(String name)throws Exception{
        var image=stage.getScene().getRoot().snapshot(null,null);var output=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<output.getHeight();y++)for(int x=0;x<output.getWidth();x++)output.setRGB(x,y,image.getPixelReader().getArgb(x,y));
        Files.createDirectories(Path.of("target/production-ui"));javax.imageio.ImageIO.write(output,"png",Path.of("target/production-ui",name+".png").toFile());
    }
    void await(BooleanSupplier condition)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(35);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>end)throw new AssertionError("Fluxo de primeiro uso não concluiu a operação.");Thread.sleep(60);}}
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(30,TimeUnit.SECONDS);}
}
