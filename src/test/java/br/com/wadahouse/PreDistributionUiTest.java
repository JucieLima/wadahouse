package br.com.wadahouse;
import br.com.wadahouse.view.*;
import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;
@EnabledIfSystemProperty(named="wadahouse.consolidationUiTest",matches="true")
class PreDistributionUiTest {
 @TempDir Path directory;
 Stage stage;Parent page;
 @Test void usersDialogsAndBrazilianDatesWorkInBothThemes()throws Exception{
  var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
  try(var context=TestSupport.start(directory)){
   TestSupport.loginDeveloper(context);var students=context.getBean(StudentService.class);
   var first=students.save(new Student(null,"Aluno Homônimo","","",LocalDate.of(2001,2,3),null,null,true));
   var second=students.save(new Student(null,"Aluno Homônimo","","",LocalDate.of(2002,3,4),null,null,true));
   fx(()->{stage=new Stage();page=context.getBean(UserManagementView.class).create();var holder=new StackPane(page);holder.setAlignment(javafx.geometry.Pos.TOP_CENTER);var scroll=new ScrollPane(holder);scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,1000,750));ThemeManager.current().watch(stage.getScene());stage.show();return null;});
   await(()->!page.isDisabled()&&student().getItems().size()==2);
   for(var theme:VisualTheme.values())for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){fx(()->{ThemeManager.current().apply(theme);stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});pulse();fx(()->{
    css();System.out.println("Visual validation: "+size[0]+"x"+size[1]+" scale="+stage.getOutputScaleY()+" theme="+theme.name());var scroll=(ScrollPane)stage.getScene().getRoot();scroll.setVvalue(0);css();
    assertThat(find("user-role").isVisible()).isTrue();find("user-name").requestFocus();assertThat(find("user-name").isFocused()).isTrue();
    if(size[0]==1366)snapshot(stage.getScene().getRoot(),"users-top-"+theme.name());scroll.setVvalue(1);css();if(size[0]==1366)snapshot(stage.getScene().getRoot(),"users-bottom-"+theme.name());return null;
   });}
   fx(()->{input("user-name").setText("Conta de teste");input("user-username").setText("aluno.vinculado");input("user-password").setText(TestSupport.PASSWORD);student().getEditor().setText("Aluno sem seleção");click("user-save");assertThat(((Label)find("user-message")).getText()).contains("Selecione um aluno");assertThat(((TableView<?>)find("user-table")).getItems()).isEmpty();student().setValue(second);click("user-save");return null;});
   await(()->!page.isDisabled()&&((TableView<?>)find("user-table")).getItems().size()==1);
   var saved=context.getBean(UserManagementService.class).list().getFirst();assertThat(saved.studentId()).isEqualTo(second.id()).isNotEqualTo(first.id());
   fx(()->{((ToggleButton)find("editTab")).fire();assertThat(find("user-save").isDisabled()).isTrue();assertThat(find("fields").isVisible()).isFalse();((TableView<User>)find("user-table")).getSelectionModel().select(saved);return null;});await(()->!page.isDisabled()&&!find("passwordBox").isVisible());
   fx(()->{assertThat(find("linkCard").isVisible()).isTrue();assertThat(student().getValue().id()).isEqualTo(second.id());assertThat(student().getEditor().getText()).contains("04/03/2002");return null;});
   for(var theme:VisualTheme.values())for(var kind:AppDialog.Kind.values())fx(()->{
    ThemeManager.current().apply(theme);var dialog=new AppDialog(kind,"Ao sair, os campos preenchidos serão descartados. Nenhuma alteração será salva.",ButtonType.CANCEL,ButtonType.OK);dialog.initOwner(stage);dialog.setHeaderText(kind==AppDialog.Kind.CONFIRMATION?"Cancelar operação?":"Mensagem de teste");dialog.show();
    var close=dialog.getDialogPane().lookup(".dialog-close");assertThat(((Button)close).getPadding().getLeft()).isZero();assertThat(close.localToScene(close.getBoundsInLocal()).getMaxX()).isLessThanOrEqualTo(dialog.getDialogPane().getWidth());
    assertThat(((Button)dialog.getDialogPane().lookupButton(ButtonType.OK)).getWidth()).isGreaterThan(80);
    if(kind==AppDialog.Kind.CONFIRMATION){assertThat(((Button)dialog.getDialogPane().lookupButton(ButtonType.CANCEL)).isDefaultButton()).isTrue();snapshot(dialog.getDialogPane(),"dialog-"+theme.name());}
    ((Button)dialog.getDialogPane().lookup(".dialog-close")).fire();assertThat(dialog.getResult()).isEqualTo(ButtonType.CANCEL);return null;
   });
   fx(()->{
    var dialog=new AppDialog(AppDialog.Kind.CONFIRMATION,"Teste de cancelamento pelo teclado",ButtonType.CANCEL,ButtonType.OK);dialog.initOwner(stage);dialog.setHeaderText("Confirmar alteração?");dialog.show();javafx.event.Event.fireEvent(dialog.getDialogPane(),new KeyEvent(KeyEvent.KEY_PRESSED,"","",KeyCode.ESCAPE,false,false,false,false));assertThat(dialog.getResult()).isEqualTo(ButtonType.CANCEL);
    var picker=new DatePicker();BrazilianDates.configure(picker);assertThat(picker.getConverter().fromString("29/02/2024")).isEqualTo(LocalDate.of(2024,2,29));picker.getEditor().setText("31/02/2026");assertThatThrownBy(()->BrazilianDates.value(picker)).hasMessageContaining("data válida");picker.getEditor().clear();assertThat(BrazilianDates.value(picker)).isNull();return null;
   });
  }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();}
 }
 Node find(String id){return page.lookup("#"+id);}
 TextInputControl input(String id){return (TextInputControl)find(id);}
 @SuppressWarnings("unchecked") ComboBox<Student> student(){return (ComboBox<Student>)find("user-student");}
 void click(String id){((ButtonBase)find(id)).fire();}
 void pulse()throws Exception{var done=new CompletableFuture<Void>();fx(()->{new javafx.animation.AnimationTimer(){public void handle(long now){stop();Platform.runLater(()->done.complete(null));}}.start();return null;});done.get(5,TimeUnit.SECONDS);}
 void css(){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();}
 void snapshot(Parent root,String name)throws Exception{var image=root.snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)bitmap.setRGB(x,y,image.getPixelReader().getArgb(x,y));Files.createDirectories(Path.of("target/consolidation-ui"));javax.imageio.ImageIO.write(bitmap,"png",Path.of("target/consolidation-ui",name+".png").toFile());}
 void await(BooleanSupplier condition)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>end)throw new AssertionError("A interface não concluiu a operação.");Thread.sleep(40);}}
 <T>T fx(Callable<T> action)throws Exception{var future=new FutureTask<T>(action);Platform.runLater(future);return future.get(30,TimeUnit.SECONDS);}
}
