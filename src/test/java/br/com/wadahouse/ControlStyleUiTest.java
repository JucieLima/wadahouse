package br.com.wadahouse;

import br.com.wadahouse.view.ContentSizing;
import br.com.wadahouse.view.VisualTheme;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.fxml.FXMLLoader;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.assertj.core.api.Assertions.*;

/** Real JavaFX CSS/layout, without Spring, database or reader. Run in its own JVM. */
@EnabledIfSystemProperty(named="wadahouse.controlsUiTest", matches="true")
class ControlStyleUiTest {
    private Stage stage;
    private Parent root;
    @Test void sharedDimensionsInteractionStatesAndFiveCompleteRows() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        var evidence=new StringBuilder("theme,resolution,rows,tableHeight,completeRows,controlHeight,compactHeight,headerHeight,rowHeight\n");
        try {
            fx(()->{
                root=FXMLLoader.load(getClass().getResource("/fxml/control-style-gallery.fxml"));
                root.getStylesheets().add(url("/css/base.css"));
                stage=new Stage();stage.setScene(new Scene(root));stage.show();root.applyCss();root.layout();
                // JavaFX requires @import before rules: standalone FXML/Scene Builder needs it too.
                assertThat(region("field").getMaxHeight()).isEqualTo(40);assertThat(region("compact").getHeight()).isEqualTo(32);
                var table=table();
                @SuppressWarnings("unchecked") var column=(TableColumn<String,String>)table.getColumns().getFirst();
                column.setCellValueFactory(c->new javafx.beans.property.SimpleStringProperty(c.getValue()));
                return null;
            });
            for(var theme:VisualTheme.values())for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                fx(()->{
                    root.getStylesheets().setAll(url("/css/base.css"),url(theme.stylesheet()),url("/css/controls.css"));
                    root.getStyleClass().removeAll("theme-original","theme-kimura");root.getStyleClass().add(theme==VisualTheme.ORIGINAL?"theme-original":"theme-kimura");
                    stage.setWidth(size[0]);stage.setHeight(size[1]);root.applyCss();ContentSizing.install(root);return null;
                });
                for(int count:List.of(0,1,5,9)){
                    fx(()->{table().getItems().setAll(java.util.stream.IntStream.rangeClosed(1,count).mapToObj(i->"Registro fictício "+i).toList());return null;});
                    settle();
                    fx(()->{
                        for(String id:List.of("field","password","combo","date","menu","split","primary","secondary","neutral","destructive","disabled"))
                            assertThat(region(id).getHeight()).as(theme+" "+id).isEqualTo(40);
                        assertThat(region("compact").getHeight()).isEqualTo(32);
                        assertThat(table().getHeight()).isBetween(80.0,270.0);
                        var flow=table().lookup(".clipped-container");var bounds=flow.localToScene(flow.getBoundsInLocal());
                        long complete=table().lookupAll(".table-row-cell").stream().filter(n->n instanceof TableRow<?> r&&!r.isEmpty()).filter(n->{var b=n.localToScene(n.getBoundsInLocal());return b.getMinY()>=bounds.getMinY()-.5 && b.getMaxY()<=bounds.getMaxY()+.5;}).count();
                        assertThat(complete).as("complete rows "+theme+" "+count).isGreaterThanOrEqualTo(Math.min(count,5));
                        evidence.append(theme).append(',').append(size[0]).append('x').append(size[1]).append(',').append(count).append(',').append(table().getHeight()).append(',').append(complete).append(",40,32,").append(((Region)table().lookup(".column-header-background")).getHeight()).append(',').append(table().lookupAll(".table-row-cell").stream().filter(n->n instanceof TableRow<?> r&&!r.isEmpty()).map(n->((Region)n).getHeight()).findFirst().orElse(0.0)).append('\n');
                        if(count==5){states();snapshot(theme.name()+"-"+size[0]+"x"+size[1]);}return null;
                    });
                }
                modal(theme,size);
            }
            Files.writeString(Path.of("target/control-style-ui/measurements.csv"),evidence);
        } finally {fx(()->{if(stage!=null)stage.hide();return null;});Platform.exit();}
    }
    private void modal(VisualTheme theme,int[] size) throws Exception {
        var controller=new br.com.wadahouse.controller.EnrollmentDialogController(()->{},()->{},()->{});
        Parent dialog=fx(()->{
            controller.show(stage,"Aluno fictício — validação visual","Indicador direito");
            var window=javafx.stage.Window.getWindows().stream().filter(w->w!=stage&&w.getScene().lookup("#biometric-enrollment-dialog")!=null).findFirst().orElseThrow();
            var content=window.getScene().getRoot();content.getStylesheets().setAll(url("/css/base.css"),url(theme.stylesheet()),url("/css/controls.css"));return content;
        });
        try {
            for(int accepted=0;accepted<=4;accepted++){
                final int count=accepted;
                fx(()->{controller.render(new br.com.wadahouse.service.biometric.EnrollmentSession.Progress(count==4?br.com.wadahouse.service.biometric.EnrollmentSession.Stage.SAVING:br.com.wadahouse.service.biometric.EnrollmentSession.Stage.REMOVE,count,"Aguarde a orientação de captura.",count<4,count==4));return null;});
                Thread.sleep(70);
                fx(()->{
                    dialog.applyCss();dialog.layout();
                    for(String id:List.of("real-biometric-enrollment-continue","real-biometric-enrollment-restart","real-biometric-cancel"))
                        assertThat(((Region)dialog.lookup("#"+id)).getHeight()).isEqualTo(40);
                    var button=dialog.lookup("#real-biometric-cancel");var bounds=dialog.sceneToLocal(button.localToScene(button.getBoundsInLocal()));
                    assertThat(bounds.getMaxY()).isLessThanOrEqualTo(dialog.getLayoutBounds().getHeight()-20);
                    assertThat(dialog.getScene().getWindow().getHeight()).isLessThan(size[1]);
                    var bar=(Region)dialog.lookup(".progress-bar .bar");assertThat(bar.getBackground().getFills().getFirst().getFill().toString()).isEqualTo("0x15803dff");
                    if(count==4)snapshot(dialog,"modal-saving-"+theme.name()+"-"+size[0]);return null;
                });
            }
            fx(()->{
                controller.failed("As capturas foram aceitas, mas a gravação não foi confirmada. Confira a pendência antes de tentar novamente.");dialog.applyCss();dialog.layout();
                assertThat(dialog.lookup("#enrollment-close").getStyleClass()).doesNotContain("primary-button");
                assertThat(((ProgressBar)dialog.lookup("#real-biometric-enrollment-bar")).getProgress()).isEqualTo(1);
                snapshot(dialog,"modal-pending-"+theme.name()+"-"+size[0]);return null;
            });
        } finally {fx(()->{controller.retire();return null;});}
        var success=new br.com.wadahouse.controller.EnrollmentDialogController(()->{},()->{},()->{});
        Parent successContent=fx(()->{
            success.show(stage,"Aluno fictício — validação visual","Indicador direito");
            var window=javafx.stage.Window.getWindows().stream().filter(w->w!=stage&&w.getScene().lookup("#biometric-enrollment-dialog")!=null).findFirst().orElseThrow();
            var content=window.getScene().getRoot();content.getStylesheets().setAll(url("/css/base.css"),url(theme.stylesheet()),url("/css/controls.css"));
            success.render(new br.com.wadahouse.service.biometric.EnrollmentSession.Progress(br.com.wadahouse.service.biometric.EnrollmentSession.Stage.SAVING,4,"Gravando",false,true));success.completed();return content;
        });
        Thread.sleep(70);
        fx(()->{
            successContent.applyCss();successContent.layout();
            assertThat(successContent.lookup("#enrollment-close").getStyleClass()).contains("primary-button");
            assertThat(((Region)successContent.lookup("#enrollment-close")).getHeight()).isEqualTo(40);
            assertThat(successContent.lookup("#real-biometric-enrollment-continue").isDisabled()).isTrue();
            assertThat(successContent.lookup("#real-biometric-enrollment-restart").isDisabled()).isTrue();
            assertThat(successContent.lookup("#real-biometric-enrollment-step").getStyleClass()).contains("enrollment-confirmed");
            snapshot(successContent,"modal-completed-"+theme.name()+"-"+size[0]);success.retire();return null;
        });
    }
    private void states(){
        for(String id:List.of("primary","secondary","neutral","destructive")){
            var variant=(Button)root.lookup("#"+id);variant.getParent().requestFocus();variant.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"),false);variant.disarm();root.applyCss();
            var normal=variant.getBackground();variant.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"),true);root.applyCss();var hover=variant.getBackground();assertThat(hover).as(id+" hover").isNotEqualTo(normal);
            variant.arm();root.applyCss();assertThat(variant.getBackground()).as(id+" pressed").isNotEqualTo(hover);variant.disarm();
            variant.setDisable(true);root.applyCss();var disabled=variant.getBackground();variant.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"),false);root.applyCss();assertThat(variant.getBackground()).as(id+" disabled hover").isEqualTo(disabled);variant.setDisable(false);
        }
        var button=(Button)root.lookup("#primary");button.requestFocus();root.applyCss();assertThat(button.isFocused()).isTrue();
        assertThat(button.getBorder().getStrokes().getFirst().getTopStroke().toString()).isEqualTo("0x64748bff");
        var disabled=(Button)root.lookup("#disabled");var original=disabled.getBackground();
        disabled.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"),true);root.applyCss();assertThat(disabled.getBackground()).isEqualTo(original);
        disabled.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"),false);
        button.getParent().requestFocus();button.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"),false);root.applyCss();var normal=button.getBackground();
        button.arm();root.applyCss();assertThat(button.getBackground()).isNotEqualTo(normal);button.disarm();
        var fired=new java.util.concurrent.atomic.AtomicInteger();button.setOnAction(e->fired.incrementAndGet());
        button.requestFocus();key(button,javafx.scene.input.KeyCode.SPACE,false,true);key(button,javafx.scene.input.KeyCode.SPACE,false,false);assertThat(fired.get()).isEqualTo(1);
        key(button,javafx.scene.input.KeyCode.TAB,false,true);assertThat(root.lookup("#secondary").isFocused()).isTrue();
        key(root.lookup("#secondary"),javafx.scene.input.KeyCode.TAB,true,true);assertThat(button.isFocused()).isTrue();
        button.setDefaultButton(true);key(root,javafx.scene.input.KeyCode.ENTER,false,true);key(root,javafx.scene.input.KeyCode.ENTER,false,false);assertThat(fired.get()).isEqualTo(2);
        button.setDefaultButton(false);
    }
    private void key(Node node,javafx.scene.input.KeyCode code,boolean shift,boolean pressed){javafx.event.Event.fireEvent(node,new javafx.scene.input.KeyEvent(pressed?javafx.scene.input.KeyEvent.KEY_PRESSED:javafx.scene.input.KeyEvent.KEY_RELEASED,"","",code,shift,false,false,false));}
    private void settle() throws Exception {for(int i=0;i<5;i++){Thread.sleep(60);fx(()->{root.applyCss();root.layout();return null;});}}
    @SuppressWarnings("unchecked") private TableView<String> table(){return (TableView<String>)root.lookup("#table");}
    private Region region(String id){return (Region)root.lookup("#"+id);}
    private String url(String path){return getClass().getResource(path).toExternalForm();}
    private void snapshot(String name) throws Exception {snapshot(root,name);}
    private void snapshot(Node node,String name) throws Exception {
        Path directory=Path.of("target/control-style-ui");Files.createDirectories(directory);var img=node.snapshot(null,null);
        var out=new java.awt.image.BufferedImage((int)img.getWidth(),(int)img.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,img.getPixelReader().getArgb(x,y));
        javax.imageio.ImageIO.write(out,"png",directory.resolve(name+".png").toFile());
    }
    private <T>T fx(Callable<T> action) throws Exception {var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
}
