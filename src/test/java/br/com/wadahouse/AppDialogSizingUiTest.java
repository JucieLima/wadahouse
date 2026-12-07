package br.com.wadahouse;

import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.dialogSizingUiTest",matches="true")
class AppDialogSizingUiTest {
    @TempDir Path directory;
    Stage owner;
    record Scenario(String name,String message,int buttons,int width){}
    @Test void heightFollowsContentAndWrappedActionsInBothThemes() throws Exception {
        var ready=new CompletableFuture<Void>();
        Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(15,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)){
            fx(()->{owner=new Stage();owner.setScene(new Scene(new StackPane(),900,700));owner.show();ThemeManager.current().watch(owner.getScene());return null;});
            var cases=List.of(new Scenario("information","Operação concluída.",1,620),
                new Scenario("confirmation","Deseja continuar?",2,620),
                new Scenario("long","Mensagem longa para conferir legibilidade e crescimento proporcional do diálogo. ".repeat(8),1,620),
                new Scenario("unsaved","Há alterações ainda não salvas. Como deseja continuar?",3,620),
                new Scenario("wrapped","Há alterações ainda não salvas. Como deseja continuar?",3,440),
                new Scenario("overflow","Mensagem extensa para conferir a rolagem quando a área útil do monitor não comporta todo o conteúdo. ".repeat(80),3,620));
            for(var theme:VisualTheme.values())for(var scenario:cases){
                var dialog=fx(()->{
                    ThemeManager.current().apply(theme);
                    ButtonType[] buttons=switch(scenario.buttons()){
                        case 1->new ButtonType[]{ButtonType.OK};
                        case 2->new ButtonType[]{ButtonType.CANCEL,ButtonType.OK};
                        default->new ButtonType[]{new ButtonType("Descartar alterações",ButtonBar.ButtonData.NO),new ButtonType("Continuar edição",ButtonBar.ButtonData.CANCEL_CLOSE),new ButtonType("Salvar e sair",ButtonBar.ButtonData.OK_DONE)};
                    };
                    var d=new AppDialog(scenario.buttons()==1?AppDialog.Kind.INFORMATION:AppDialog.Kind.CONFIRMATION,scenario.message(),buttons);
                    d.initOwner(owner);d.setHeaderText(scenario.buttons()==3?"Alterações não salvas":"Informação");
                    if(scenario.name().equals("information"))d.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
                    if(scenario.buttons()==3)d.getDialogPane().lookupButton(buttons[2]).setDisable(true);
                    d.show();d.setWidth(scenario.width());return d;
                });
                pulse();pulse();
                fx(()->{
                    var pane=dialog.getDialogPane();pane.applyCss();pane.layout();
                    var scroll=(ScrollPane)pane.lookup(".content-scroll");var body=(Region)scroll.getContent();
                    var footer=(FlowPane)pane.lookup(".dialog-actions");
                    double lastBottom=footer.getChildren().stream().mapToDouble(n->n.localToScene(n.getBoundsInLocal()).getMaxY()).max().orElseThrow();
                    double gap=pane.getHeight()-lastBottom;
                    System.out.printf(Locale.ROOT,"Dialog %s %s: width=%.1f height=%.1f pref=%.1f footer=%.1f bottomGap=%.1f body=%.1f viewport=%.1f scale=%.2f%n",theme,scenario.name(),pane.getWidth(),pane.getHeight(),pane.prefHeight(pane.getWidth()),footer.getHeight(),gap,body.getHeight(),scroll.getViewportBounds().getHeight(),owner.getOutputScaleY());
                    snapshot(pane,scenario.name()+"-"+theme.name());
                    assertThat(gap).as("Only the footer's bottom padding should remain").isBetween(27.0,31.0);
                    for(var type:pane.getButtonTypes()){
                        var button=(Button)pane.lookupButton(type);
                        assertThat(((javafx.scene.text.Text)button.lookup(".text")).getText()).isEqualTo(button.getText());
                        assertThat(button.localToScene(button.getBoundsInLocal()).getMaxY()).isLessThanOrEqualTo(pane.getHeight());
                    }
                    var bounds=Screen.getScreensForRectangle(owner.getX()+owner.getWidth()/2,owner.getY()+owner.getHeight()/2,1,1).getFirst().getVisualBounds();
                    assertThat(dialog.getHeight()).isLessThanOrEqualTo(bounds.getHeight()-23);
                    double centeredY=Math.max(bounds.getMinY(),Math.min(owner.getY()+(owner.getHeight()-dialog.getHeight())/2,bounds.getMaxY()-dialog.getHeight()));
                    assertThat(dialog.getY()).as("Centered after the final height is known").isCloseTo(centeredY,within(1.5));
                    if(scenario.name().equals("overflow"))assertThat(body.getHeight()).isGreaterThan(scroll.getViewportBounds().getHeight());
                    else{
                        assertThat(body.getHeight()).isLessThanOrEqualTo(scroll.getViewportBounds().getHeight()+1);
                        assertThat(scroll.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar b&&b.getOrientation()==javafx.geometry.Orientation.VERTICAL)).noneMatch(Node::isVisible);
                    }
                    if(scenario.name().equals("wrapped"))assertThat(footer.getHeight()).isGreaterThan(140);
                    if(scenario.buttons()==3){assertThat(pane.lookupButton(pane.getButtonTypes().getLast()).isDisabled()).isTrue();assertThat(((Button)pane.lookupButton(pane.getButtonTypes().get(1))).isDefaultButton()).isTrue();}
                    dialog.close();return null;
                });
            }
        }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))if(w instanceof Stage stage)stage.hide();return null;});Platform.exit();}
    }
    void pulse()throws Exception{var done=new CompletableFuture<Void>();fx(()->{new javafx.animation.AnimationTimer(){public void handle(long now){stop();Platform.runLater(()->done.complete(null));}}.start();return null;});done.get(5,TimeUnit.SECONDS);}
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
    void snapshot(Parent root,String name)throws Exception{
        var pixels=root.snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)pixels.getWidth(),(int)pixels.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<pixels.getHeight();y++)for(int x=0;x<pixels.getWidth();x++)bitmap.setRGB(x,y,pixels.getPixelReader().getArgb(x,y));
        Files.createDirectories(Path.of("target/dialog-sizing-ui"));javax.imageio.ImageIO.write(bitmap,"png",Path.of("target/dialog-sizing-ui",name+".png").toFile());
    }
}
