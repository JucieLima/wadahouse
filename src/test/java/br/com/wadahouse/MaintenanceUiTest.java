package br.com.wadahouse;

import br.com.wadahouse.controller.*;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.maintenanceUiTest",matches="true")
class MaintenanceUiTest {
 @TempDir Path directory; Stage stage;
 @Test void realFxmlBothThemesResponsiveSettingsRecoveryAndStartup() throws Exception {
  var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
  try(var context=TestSupport.start(directory)){
   TestSupport.loginDeveloper(context);
   var controller=context.getBean(MaintenanceController.class);
   ScrollPane scroll=fx(()->{
    var loader=new FXMLLoader(getClass().getResource("/fxml/maintenance-settings.fxml"));loader.setControllerFactory(t->controller);
    Parent content=loader.load();var pane=new ScrollPane(content);pane.setFitToWidth(true);pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
    stage=new Stage();stage.setScene(new Scene(pane,1100,700));ThemeManager.install(pane);stage.show();return pane;
   });
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
   while(fx(()->scroll.getContent().isDisabled())){if(System.nanoTime()>deadline)throw new AssertionError("Configurações não carregadas");Thread.sleep(50);}
   for(var theme:VisualTheme.values())for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
    fx(()->{ThemeManager.current().apply(theme);stage.setWidth(size[0]-280);stage.setHeight(size[1]-100);return null;});Thread.sleep(250);
    fx(()->{scroll.setVvalue(0);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
     assertThat(scroll.getContent().getBoundsInParent().getWidth()).isLessThanOrEqualTo(scroll.getViewportBounds().getWidth()+1);
     assertThat(((Button)scroll.lookup("#settings-save-biometric")).getWidth()).isGreaterThan(150);
     screenshot("settings-"+theme+"-"+size[0]+"-top");return null;});
    fx(()->{scroll.setVvalue(1);return null;});Thread.sleep(150);
    fx(()->{stage.getScene().getRoot().layout();screenshot("settings-"+theme+"-"+size[0]+"-backup");
     var backup=(Button)scroll.lookup("#backup-create");assertThat(backup.getWidth()).isGreaterThan(120);assertThat(backup.getHeight()).isGreaterThan(25);
     return null;});
   }
   fx(()->{assertThat(((TextField)scroll.lookup("#backup-destination")).isEditable()).isFalse();assertThat(((CheckBox)scroll.lookup("#backup-automatic-enabled")).isSelected()).isFalse();var changed=(ComboBox<?>)scroll.lookup("#settings-biometric-port");changed.getEditor().setText("COM7");
    var left=new java.util.concurrent.atomic.AtomicBoolean();controller.requestLeave("Painel geral",()->left.set(true));assertThat(left.get()).isFalse();
    var pane=Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()).map(w->w.getScene().getRoot()).filter(n->n instanceof DialogPane).map(n->(DialogPane)n).findFirst().orElseThrow();
    ((Button)pane.lookupButton(ButtonType.CANCEL)).fire();assertThat(changed.getEditor().getText()).isEqualTo("COM7");assertThat(left.get()).isFalse();
    controller.requestLeave("Painel geral",()->left.set(true));pane=Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()).map(w->w.getScene().getRoot()).filter(n->n instanceof DialogPane).map(n->(DialogPane)n).findFirst().orElseThrow();
    var discard=pane.getButtonTypes().stream().filter(t->t.getButtonData()==ButtonBar.ButtonData.NO).findFirst().orElseThrow();((Button)pane.lookupButton(discard)).fire();assertThat(left.get()).isTrue();controller.dispose();return null;});
   for(var theme:VisualTheme.values()){fx(()->{
    var recovery=new RecoveryController(directory.resolve("not-created"),null);var loader=new FXMLLoader(getClass().getResource("/fxml/recovery-assistant.fxml"));loader.setControllerFactory(t->recovery);Parent root=loader.load();stage.getScene().setRoot(root);ThemeManager.install(root);ThemeManager.current().apply(theme);stage.setWidth(1000);stage.setHeight(668);root.applyCss();root.layout();
    return null;});Thread.sleep(250);fx(()->{Parent root=stage.getScene().getRoot();root.applyCss();root.layout();
    assertThat(root.lookup("#recovery-restore").isDisabled()).isTrue();assertThat(((TextField)root.lookup("#recovery-destination")).getText()).contains("not-created");screenshot("recovery-"+theme);return null;
   });}
   assertThat(directory.resolve("not-created")).doesNotExist();
   fx(()->{var loader=new FXMLLoader(getClass().getResource("/fxml/startup-check.fxml"));loader.setControllerFactory(t->new StartupCheckController(directory,"Permissões inadequadas: use a manutenção assistida."));Parent root=loader.load();stage.getScene().setRoot(root);ThemeManager.install(root);root.applyCss();root.layout();screenshot("startup-recovery");return null;});
  }
  try{
   fx(()->{ThemeManager.initializeStandalone(directory.resolve("independent/config"));var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Conferência independente sem Spring nem banco.",ButtonType.YES,ButtonType.CANCEL);dialog.initOwner(stage);dialog.show();assertThat(dialog.isShowing()).isTrue();((Button)dialog.getDialogPane().lookupButton(ButtonType.CANCEL)).fire();return null;});
   assertThat(directory.resolve("independent")).doesNotExist();
  }finally{fx(()->{stage.hide();return null;});Platform.exit();}
 }
 private <T>T fx(Callable<T> call)throws Exception{var task=new FutureTask<>(call);Platform.runLater(task);return task.get(30,TimeUnit.SECONDS);}
 private void screenshot(String name)throws Exception{
  var image=stage.getScene().getRoot().snapshot(null,null);var out=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);var pixels=image.getPixelReader();for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,pixels.getArgb(x,y));Path file=Path.of("target/maintenance-0.9.2",name+".png");Files.createDirectories(file.getParent());javax.imageio.ImageIO.write(out,"png",file.toFile());
 }
}
