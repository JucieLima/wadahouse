package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.monitorUiTest",matches="true")
class BiometricMonitorUiTest {
    @TempDir Path directory;
    Stage stage;
    @Test void fxmlNavigationMonitoringKeyboardAndThreeResolutions() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        var f=new BiometricAttendanceMonitorTest();f.directory=directory;f.setup();var lesson=f.running();
        try {
            fx(()->{stage=new Stage();f.context.getBean(MainWindow.class).show(stage);((TextField)find("login-username")).setText("jucie");((TextField)find("login-password")).setText(TestSupport.PASSWORD);click("login-submit");return null;});
            await(()->find("nav-sessions")!=null);fx(()->{((ToggleButton)find("nav-sessions")).fire();return null;});
            await(()->find("lesson-biometric-monitor")!=null && !find("lesson-biometric-monitor").isDisabled());
            fx(()->{((DatePicker)find("lesson-from")).setValue(f.time.today().minusDays(1));click("lesson-refresh");return null;});
            await(()->!find("sessions-root").isDisabled());
            fx(()->{click("lesson-biometric-monitor");return null;});
            await(()->find("monitor-start")!=null && !find("monitor-refresh").isDisabled());
            fx(()->{assertThat(((ComboBox<?>)find("monitor-lesson")).getItems()).hasSize(1);return null;});
            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}) {
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);scrollMonitor(0);return null;});
                await(()->stage.getScene().getWidth()>size[0]-40);
                Thread.sleep(150);
                fx(()->{
                    var scroll=(ScrollPane)find("biometric-monitor");scrollMonitor(0);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                    for(String selector:List.of(".monitor-card",".monitor-result",".button"))for(Node n:scroll.lookupAll(selector))if(n.isVisible()){
                        var bounds=scroll.getContent().sceneToLocal(n.localToScene(n.getBoundsInLocal()));
                        assertThat(bounds.getMinX()).isGreaterThanOrEqualTo(-0.5);assertThat(bounds.getMaxX()).isLessThanOrEqualTo(scroll.getContent().getBoundsInLocal().getWidth()+0.5);
                    }
                    find("monitor-back").requestFocus();press(find("monitor-back"),KeyCode.TAB,false);assertThat(stage.getScene().getFocusOwner()).isNotEqualTo(find("monitor-back"));
                    press(stage.getScene().getFocusOwner(),KeyCode.TAB,true);assertThat(find("monitor-back").isFocused()).isTrue();
                    find("monitor-lesson").requestFocus();press(find("monitor-lesson"),KeyCode.TAB,false);assertThat(find("monitor-automatic").isFocused()).isTrue();
                    press(find("monitor-automatic"),KeyCode.TAB,true);assertThat(find("monitor-lesson").isFocused()).isTrue();
                    var automatic=(CheckBox)find("monitor-automatic");automatic.requestFocus();press(automatic,KeyCode.SPACE,false);assertThat(automatic.isSelected()).isTrue();press(automatic,KeyCode.SPACE,false);assertThat(automatic.isSelected()).isFalse();
                    screenshot("monitor-"+size[0]+"x"+size[1]+"-top");scrollMonitor(1);return null;
                });
                // Allow a JavaFX pulse to update the viewport after changing its scroll position.
                Thread.sleep(150);
                fx(()->{var scroll=(ScrollPane)find("biometric-monitor");stage.getScene().getRoot().layout();assertThat(scroll.getVvalue()).isEqualTo(1);assertVisibleInViewport(find("monitor-details"));screenshot("monitor-"+size[0]+"x"+size[1]+"-bottom");return null;});
            }
            fx(()->{((ComboBox<?>)find("monitor-lesson")).getSelectionModel().selectFirst();click("monitor-start");return null;});
            await(()->f.captures.get()==1);f.scan(900001);await(()->((Label)find("monitor-result")).getText().equals("Presença registrada"));
            fx(()->{assertThat(((Label)find("monitor-pupil")).getText()).contains("Aluno fictício");assertThat(((Label)find("monitor-belt")).getText()).contains("Azul");return null;});
            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);scrollMonitor(0);return null;});Thread.sleep(400);
                fx(()->{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();assertThat(((TitledPane)find("monitor-configuration")).isExpanded()).isFalse();assertVisibleInViewport(find("monitor-identification"));screenshot("monitor-"+size[0]+"x"+size[1]+"-recorded");return null;});
            }
            await(()->!find("monitor-pause").isDisabled());fx(()->{click("monitor-pause");return null;});await(()->!find("monitor-resume").isDisabled());
            fx(()->{click("monitor-resume");return null;});await(()->!find("monitor-pause").isDisabled());
            fx(()->{click("monitor-back");return null;});await(()->find("sessions-root")!=null && !find("sessions-root").isDisabled() && f.monitor.running());
            fx(()->{assertThat(((DatePicker)find("lesson-from")).getValue()).isEqualTo(f.time.today().minusDays(1));return null;});
            assertThat(f.repo.attendance(lesson.id())).hasSize(1);
            fx(()->{click("lesson-biometric-monitor");return null;});await(()->find("monitor-stop")!=null && !find("monitor-stop").isDisabled());
            fx(()->{((CheckBox)find("monitor-automatic")).setSelected(true);return null;});await(()->f.monitor.running());
            fx(()->{((ToggleButton)find("nav-dashboard")).fire();return null;});await(()->find("dashboard-root")!=null && f.monitor.running());
            f.context.getBean(AuthenticationService.class).login("teacher43",TestSupport.PASSWORD);
            fx(()->{stage.setScene(new Scene(f.context.getBean(TrainingSessionView.class).create(),1100,800));return null;});
            fx(()->{assertThat(find("lesson-biometric-monitor").isVisible()).isFalse();assertThat(find("lesson-biometric-monitor").isManaged()).isFalse();return null;});
        } finally {
            fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});f.shutdown();Platform.exit();
        }
    }
    Node find(String id){return stage.getScene().lookup("#"+id);}
    void click(String id){((Button)find(id)).fire();}
    void press(Node node,KeyCode code,boolean shift){node.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,shift,false,false,false));node.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED,"","",code,shift,false,false,false));}
    void scrollMonitor(double value){for(var node=(javafx.scene.Parent)find("biometric-monitor");node!=null;node=node.getParent())if(node instanceof ScrollPane scroll)scroll.setVvalue(value);}
    void assertVisibleInViewport(Node node){
        var bounds=node.localToScene(node.getBoundsInLocal());
        for(var parent=node.getParent();parent!=null;parent=parent.getParent())if(parent instanceof ScrollPane scroll){
            var viewport=scroll.lookup(".viewport");var view=viewport.localToScene(viewport.getBoundsInLocal());
            assertThat(bounds.getMinY()).isGreaterThanOrEqualTo(view.getMinY()-1);assertThat(bounds.getMaxY()).isLessThanOrEqualTo(view.getMaxY()+1);
        }
    }
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<>(action);Platform.runLater(task);return task.get(30,TimeUnit.SECONDS);}
    void await(BooleanSupplier condition)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!fx(condition::getAsBoolean)&&System.nanoTime()<end)Thread.sleep(50);assertThat(fx(condition::getAsBoolean)).isTrue();}
    void screenshot(String name)throws Exception{
        var image=stage.getScene().getRoot().snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);var pixels=image.getPixelReader();
        for(int y=0;y<bitmap.getHeight();y++)for(int x=0;x<bitmap.getWidth();x++)bitmap.setRGB(x,y,pixels.getArgb(x,y));
        Path path=Path.of("target","phase43",name+".png");Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(bitmap,"png",path.toFile());
    }
}
