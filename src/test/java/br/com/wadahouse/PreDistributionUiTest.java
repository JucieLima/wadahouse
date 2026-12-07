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
   fx(()->{
    var from=new DatePicker();var to=new DatePicker();BrazilianDates.configure(from);BrazilianDates.configure(to);
    from.setValue(LocalDate.of(2026,12,6));to.setValue(LocalDate.of(2027,1,5));
    assertThat(from.getSkin()).isNull();assertThat(from.getEditor().getText()).isEqualTo("06/12/2026");assertThat(to.getEditor().getText()).isEqualTo("05/01/2027");
    TrainingSessionService.validatePeriod(BrazilianDates.value(from),BrazilianDates.value(to));
    from.getEditor().clear();assertThat(BrazilianDates.value(from)).isNull();
    return null;
   });
   fx(()->{stage=new Stage();page=context.getBean(UserManagementView.class).create();var holder=new StackPane(page);holder.setAlignment(javafx.geometry.Pos.TOP_CENTER);var scroll=new ScrollPane(holder);scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,1000,750));ThemeManager.current().watch(stage.getScene());stage.show();return null;});
   await(()->!page.isDisabled()&&student().getItems().size()==2);
   for(var theme:VisualTheme.values())for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){fx(()->{ThemeManager.current().apply(theme);stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});pulse();fx(()->{
    css();System.out.println("Visual validation: "+size[0]+"x"+size[1]+" scale="+stage.getOutputScaleY()+" theme="+theme.name());var scroll=(ScrollPane)stage.getScene().getRoot();scroll.setVvalue(0);css();
    assertThat(page.getBoundsInParent().getWidth()).isGreaterThan(size[0]-100);assertThat(find("user-role").isVisible()).isTrue();find("user-name").requestFocus();assertThat(find("user-name").isFocused()).isTrue();
    if(size[0]==1366)snapshot(stage.getScene().getRoot(),"users-top-"+theme.name());scroll.setVvalue(1);css();if(size[0]==1366)snapshot(stage.getScene().getRoot(),"users-bottom-"+theme.name());return null;
   });}
   fx(()->{input("user-name").setText("Conta de teste");input("user-username").setText("aluno.vinculado");input("user-password").setText(TestSupport.PASSWORD);student().getEditor().setText("Aluno sem seleção");click("user-save");assertThat(((Label)find("user-message")).getText()).contains("Selecione um aluno");assertThat(((TableView<?>)find("user-table")).getItems()).isEmpty();student().setValue(first);assertThat(input("user-name").getText()).isEqualTo(first.fullName());assertThat(input("user-name").isEditable()).isFalse();student().setValue(null);assertThat(input("user-name").isEditable()).isTrue();student().setValue(second);click("user-save");return null;});
   await(()->!page.isDisabled()&&((TableView<?>)find("user-table")).getItems().size()==1);
   var saved=context.getBean(UserManagementService.class).list().getFirst();assertThat(saved.studentId()).isEqualTo(second.id()).isNotEqualTo(first.id());
   fx(()->{((ToggleButton)find("editTab")).fire();assertThat(find("user-save").isDisabled()).isTrue();assertThat(find("fields").isVisible()).isFalse();((TableView<User>)find("user-table")).getSelectionModel().select(saved);return null;});await(()->!page.isDisabled()&&!find("passwordBox").isVisible());
   fx(()->{assertThat(input("user-name").isEditable()).isFalse();assertThat(input("user-name").getText()).isEqualTo(second.fullName());assertThat(find("linkCard").isVisible()).isTrue();assertThat(student().getValue().id()).isEqualTo(second.id());assertThat(student().getEditor().getText()).contains("04/03/2002");return null;});
   fx(()->{((ToggleButton)find("newTab")).fire();assertThat(((Label)find("user-message")).getText()).isEmpty();assertThat(input("user-name").isEditable()).isTrue();return null;});
   for(var theme:VisualTheme.values())for(var kind:AppDialog.Kind.values())fx(()->{
    ThemeManager.current().apply(theme);var dialog=new AppDialog(kind,"Ao sair, os campos preenchidos serão descartados. Nenhuma alteração será salva.",ButtonType.CANCEL,ButtonType.OK);dialog.initOwner(stage);dialog.setHeaderText(kind==AppDialog.Kind.CONFIRMATION?"Cancelar operação?":"Mensagem de teste");dialog.show();
    var close=dialog.getDialogPane().lookup(".dialog-close");assertThat(((Button)close).getPadding().getLeft()).isZero();assertThat(close.localToScene(close.getBoundsInLocal()).getMaxX()).isLessThanOrEqualTo(dialog.getDialogPane().getWidth());
    var positive=(Button)dialog.getDialogPane().lookupButton(ButtonType.OK);assertThat(positive.getWidth()).isGreaterThanOrEqualTo(positive.prefWidth(-1)-1);assertThat(((javafx.scene.text.Text)positive.lookup(".text")).getText()).isEqualTo(positive.getText());
    if(kind==AppDialog.Kind.CONFIRMATION){assertThat(((Button)dialog.getDialogPane().lookupButton(ButtonType.CANCEL)).isDefaultButton()).isTrue();snapshot(dialog.getDialogPane(),"dialog-"+theme.name());}
    ((Button)dialog.getDialogPane().lookup(".dialog-close")).fire();assertThat(dialog.getResult()).isEqualTo(ButtonType.CANCEL);return null;
   });
   for(var theme:VisualTheme.values())for(int width:new int[]{620,440}){
    var discard=new ButtonType("Descartar alterações",ButtonBar.ButtonData.NO);var stay=new ButtonType("Continuar edição",ButtonBar.ButtonData.CANCEL_CLOSE);var save=new ButtonType("Salvar e sair",ButtonBar.ButtonData.OK_DONE);
    var dialog=fx(()->{ThemeManager.current().apply(theme);var d=new AppDialog(AppDialog.Kind.CONFIRMATION,"Há campos de senha preenchidos. Conclua ou limpe esses campos antes de salvar e sair.",discard,stay,save);d.initOwner(stage);d.setHeaderText("Você possui alterações ainda não salvas.");((Button)d.getDialogPane().lookupButton(save)).setDisable(true);d.show();d.setWidth(width);return d;});pulse();
    fx(()->{
     dialog.getDialogPane().applyCss();dialog.getDialogPane().layout();assertThat(dialog.getDialogPane().getWidth()).isCloseTo(width,within(1.5));
     for(var action:List.of(discard,stay,save)){var button=(Button)dialog.getDialogPane().lookupButton(action);assertThat(((javafx.scene.text.Text)button.lookup(".text")).getText()).isEqualTo(action.getText());assertThat(button.getWidth()).isGreaterThanOrEqualTo(button.prefWidth(-1)-1);assertThat(button.localToScene(button.getBoundsInLocal()).getMaxX()).isLessThanOrEqualTo(dialog.getDialogPane().getWidth()+1);assertThat(button.localToScene(button.getBoundsInLocal()).getMaxY()).isLessThanOrEqualTo(dialog.getDialogPane().getHeight()+1);}
     assertThat(dialog.getDialogPane().lookupButton(save).isDisabled()).as("Salvar permanece desabilitado").isTrue();assertThat(((Button)dialog.getDialogPane().lookupButton(stay)).isDefaultButton()).as("Continuar edição permanece padrão").isTrue();
     assertThat(((Stage)dialog.getDialogPane().getScene().getWindow()).getStyle()).isEqualTo(StageStyle.TRANSPARENT);
     var params=new SnapshotParameters();params.setFill(javafx.scene.paint.Color.TRANSPARENT);assertThat(dialog.getDialogPane().snapshot(params,null).getPixelReader().getColor(0,0).getOpacity()).isZero();
     var bar=dialog.getDialogPane().lookup(".app-dialog-bar");var window=dialog.getDialogPane().getScene().getWindow();double initialX=window.getX(),initialY=window.getY();
     bar.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED,bar,initialX+20,initialY+20));bar.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED,bar,initialX-30,initialY+35));assertThat(window.getX()).isEqualTo(initialX-50);assertThat(window.getY()).isEqualTo(initialY+15);
     snapshot(dialog.getDialogPane(),"three-actions-"+theme.name()+"-"+width);((Button)dialog.getDialogPane().lookup(".dialog-close")).fire();assertThat(dialog.getResult()).isEqualTo(stay);return null;
    });
   }
   for(String text:List.of("Mensagem curta.","Mensagem extensa para verificar a centralização após a definição final do tamanho. ".repeat(20))){
    var centered=fx(()->{stage.setWidth(900);stage.setHeight(720);stage.setX(70);stage.setY(20);var dialog=new AppDialog(AppDialog.Kind.CONFIRMATION,text,ButtonType.CANCEL,ButtonType.OK);dialog.initOwner(stage);dialog.setHeaderText("Confirme a operação");dialog.show();return dialog;});pulse();
    double[] moved=fx(()->{var window=centered.getDialogPane().getScene().getWindow();var bounds=Screen.getScreensForRectangle(stage.getX()+stage.getWidth()/2,stage.getY()+stage.getHeight()/2,1,1).getFirst().getVisualBounds();double x=Math.max(bounds.getMinX(),Math.min(stage.getX()+(stage.getWidth()-window.getWidth())/2,bounds.getMaxX()-window.getWidth()));double y=Math.max(bounds.getMinY(),Math.min(stage.getY()+(stage.getHeight()-window.getHeight())/2,bounds.getMaxY()-window.getHeight()));assertThat(window.getX()).isCloseTo(x,within(1.5));assertThat(window.getY()).isCloseTo(y,within(1.5));var bar=centered.getDialogPane().lookup(".app-dialog-bar");bar.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED,bar,window.getX()+20,window.getY()+20));bar.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED,bar,window.getX()+55,window.getY()+40));return new double[]{window.getX(),window.getY()};});pulse();
    fx(()->{var window=centered.getDialogPane().getScene().getWindow();assertThat(window.getX()).isCloseTo(moved[0],within(1.0));assertThat(window.getY()).isCloseTo(moved[1],within(1.0));centered.close();return null;});
   }
   for(var theme:VisualTheme.values()){
    DatePicker picker=fx(()->{ThemeManager.current().apply(theme);var control=new DatePicker(LocalDate.of(2026,12,6));BrazilianDates.configure(control);((VBox)page).getChildren().addFirst(control);((ScrollPane)stage.getScene().getRoot()).setVvalue(0);css();control.show();return control;});pulse();
    fx(()->{var popup=Window.getWindows().stream().filter(w->w instanceof PopupWindow&&w.isShowing()&&w.getScene().getRoot().lookup(".date-picker-popup")!=null).findFirst().orElseThrow();var content=(Parent)popup.getScene().getRoot().lookup(".date-picker-popup");popup.getScene().getRoot().applyCss();popup.getScene().getRoot().layout();
     var cells=content.lookupAll(".day-cell");assertThat(cells).hasSize(42);
     if(theme==VisualTheme.KIMURA_WADA){
      for(var node:content.lookupAll(".day-name-cell"))assertThat(((Labeled)node).getTextFill()).isEqualTo(javafx.scene.paint.Color.WHITE);
      for(var node:cells)if(node.getStyleClass().contains("selected"))assertThat(((Labeled)node).getTextFill()).isEqualTo(javafx.scene.paint.Color.WHITE);
      var common=(DateCell)cells.stream().filter(n->!n.getStyleClass().contains("today")&&!n.getStyleClass().contains("selected")&&!n.getStyleClass().contains("previous-month")&&!n.getStyleClass().contains("next-month")).findFirst().orElseThrow();assertThat(common.getBorder().getStrokes().getFirst().getTopStroke()).isEqualTo(javafx.scene.paint.Color.web("#eeeeee"));
     }
     snapshot(content,"calendar-"+theme.name());picker.hide();((VBox)page).getChildren().remove(picker);return null;});
   }
   fx(()->{
    var dialog=new AppDialog(AppDialog.Kind.CONFIRMATION,"Teste de cancelamento pelo teclado",ButtonType.CANCEL,ButtonType.OK);dialog.initOwner(stage);dialog.setHeaderText("Confirmar alteração?");dialog.show();javafx.event.Event.fireEvent(dialog.getDialogPane(),new KeyEvent(KeyEvent.KEY_PRESSED,"","",KeyCode.ESCAPE,false,false,false,false));assertThat(dialog.getResult()).isEqualTo(ButtonType.CANCEL);
    var picker=new DatePicker();BrazilianDates.configure(picker);assertThat(picker.getConverter().fromString("29/02/2024")).isEqualTo(LocalDate.of(2024,2,29));picker.getEditor().setText("31/02/2026");assertThatThrownBy(()->BrazilianDates.value(picker)).hasMessageContaining("data válida");picker.getEditor().clear();assertThat(BrazilianDates.value(picker)).isNull();return null;
   });
  }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();}
 }
 javafx.scene.input.MouseEvent mouse(javafx.event.EventType<javafx.scene.input.MouseEvent> type,Node target,double x,double y){return new javafx.scene.input.MouseEvent(type,20,20,x,y,MouseButton.PRIMARY,1,false,false,false,false,true,false,false,false,false,true,new PickResult(target,20,20));}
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
