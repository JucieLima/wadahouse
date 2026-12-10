package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.AttendanceAutomationRepository;
import br.com.wadahouse.service.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.operationsUiTest",matches="true")
class OperationalDashboardUiTest {
    @TempDir Path directory;
    Stage stage;
    Node find(String id){return stage.getScene().lookup("#"+id);}
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
    void await(BooleanSupplier test)throws Exception{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!fx(test::getAsBoolean)&&System.nanoTime()<until)Thread.sleep(50);assertThat(fx(test::getAsBoolean)).isTrue();}
    @Test void resolvesIdentificationAndOpensExactLessonFromPersistentNoticeAtThreeSizes()throws Exception{
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        var f=new BiometricAttendanceMonitorTest();f.directory=directory;f.setup();var lesson=f.running();
        var other=f.classes.save(new TrainingClass(null,"Outra aula empatada","","Jiu-Jitsu","Livre",null,true,null,null));f.classes.assignTeacher(other.id(),f.teacher,true);f.classes.enroll(other.id(),f.pupil.id(),"");
        f.jdbc.update("UPDATE class_enrollment SET enrolled_at=?",f.time.now().minusSeconds(86400).toString());
        f.sessions.create(new TrainingSessionService.Draft(other.id(),f.time.today(),lesson.start(),lesson.end(),f.teacher,TrainingSession.Type.EXTRAORDINARY,null,"Aula simultânea autorizada",false),Set.of(lesson.id()));
        f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);f.monitor.stop().join();
        var repository=f.context.getBean(AttendanceAutomationRepository.class);repository.notice("review:"+lesson.id(),lesson.id(),"Encerramento automático impedido [MISSING_COVERAGE]: há uma frequência obrigatória indefinida e falta comprovação integral da coleta. Nenhuma falta será atribuída automaticamente. Confira e defina as frequências ou encerre manualmente.",f.time.now());
        try{
            fx(()->{var loader=new FXMLLoader(getClass().getResource("/fxml/main-window.fxml"));loader.setControllerFactory(f.context::getBean);var root=(Parent)loader.load();stage=new Stage();var scene=new Scene(root,1366,768);scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());stage.setScene(scene);stage.show();return null;});
            await(()->find("notices")!=null&&!find("notices").isDisabled()&&((ComboBox<?>)find("pending")).getItems().size()==1);
            await(()->find("dashboard-data").isVisible());
            fx(()->{assertThat(find("dashboard-warnings").isManaged()).isTrue();assertThat(((ListView<?>)find("notices")).getItems()).anyMatch(n->n.toString().contains("MISSING_COVERAGE"));var noticeList=(ListView<?>)find("notices");noticeList.requestFocus();noticeList.getSelectionModel().selectFirst();noticeList.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.END,false,false,false,false));assertThat(noticeList.getSelectionModel().getSelectedItem().toString()).contains("MISSING_COVERAGE");stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();screenshot("dashboard-refinement-warning");return null;});
            for(var theme:br.com.wadahouse.view.VisualTheme.values()){fx(()->{br.com.wadahouse.view.ThemeManager.current().apply(theme);return null;});
            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});Thread.sleep(150);
                fx(()->{
                    var root=stage.getScene().getRoot();root.applyCss();root.layout();
                    for(Node p=find("notices").getParent();p!=null;p=p.getParent())if(p instanceof ScrollPane scroll)scroll.setVvalue(1);
                    root.layout();for(String id:List.of("notices","candidates","pending","resolve")){var b=find(id).localToScene(find(id).getBoundsInLocal());assertThat(b.getMinX()).isGreaterThanOrEqualTo(0);assertThat(b.getMaxX()).isLessThanOrEqualTo(stage.getScene().getWidth()+1);}
                    for(Node node=find("state").getParent();node!=null;node=node.getParent())if(node instanceof ScrollPane scroll){
                        var bounds=scroll.getContent().sceneToLocal(find("state").getParent().localToScene(find("state").getParent().getBoundsInLocal()));
                        double range=Math.max(1,scroll.getContent().getBoundsInLocal().getHeight()-scroll.getViewportBounds().getHeight());
                        scroll.setVvalue(Math.max(0,Math.min(1,(bounds.getMinY()-8)/range)));root.layout();screenshot("operations-"+theme.name()+"-"+size[0]+"x"+size[1]+"-top");
                        scroll.setVvalue(1);root.layout();screenshot("operations-"+theme.name()+"-"+size[0]+"x"+size[1]+"-bottom");
                    }
                    return null;
                });
            }
            }
            var noticesBefore=repository.notices();var pendingBefore=repository.pending();
            fx(()->{((Button)find("dashboard-dismiss-warning")).fire();assertThat(find("dashboard-warnings").isManaged()).isFalse();return null;});
            assertThat(repository.notices()).isEqualTo(noticesBefore);assertThat(repository.pending()).isEqualTo(pendingBefore);
            fx(()->{stage.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals("Atualizar pendências")).map(n->(Button)n).findFirst().orElseThrow().fire();return null;});
            await(()->!find("notices").isDisabled());
            fx(()->{assertThat(find("dashboard-warnings").isVisible()).isFalse();return null;});
            repository.notice("review:new",lesson.id(),"Nova ocorrência para conferência",f.time.now());
            fx(()->{stage.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals("Atualizar pendências")).map(n->(Button)n).findFirst().orElseThrow().fire();return null;});
            await(()->find("dashboard-warnings").isVisible()&&!find("notices").isDisabled());
            await(()->!find("notices").isDisabled());
            fx(()->{
                find("terminal").requestFocus();find("terminal").fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.TAB,false,false,false,false));
                assertThat(stage.getScene().getFocusOwner()).isEqualTo(find("monitor"));
                find("monitor").fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.TAB,true,false,false,false));
                assertThat(stage.getScene().getFocusOwner()).isEqualTo(find("terminal"));return null;
            });
            fx(()->{((ComboBox<?>)find("pending")).getSelectionModel().selectFirst();((ComboBox<?>)find("candidates")).getSelectionModel().selectFirst();((TextArea)find("reason")).setText("Conferência do professor pela interface");((Button)find("resolve")).fire();return null;});
            await(()->!find("notices").isDisabled()&&((ComboBox<?>)find("pending")).getItems().isEmpty());assertThat(repository.pending()).isEmpty();assertThat(f.repo.attendance(lesson.id())).hasSize(1);
            fx(()->{@SuppressWarnings("unchecked") var list=(ListView<AttendanceAutomationRepository.Notice>)find("notices");list.getSelectionModel().select(list.getItems().stream().filter(n->Objects.equals(n.sessionId(),lesson.id())).findFirst().orElseThrow());((Button)find("openLesson")).fire();return null;});
            await(()->find("lesson-managementPage")!=null&&find("lesson-managementPage").isVisible()&&!find("sessions-root").isDisabled());
            fx(()->{assertThat(((Label)find("lesson-selection")).getText()).contains("Turma 43");assertThat(find("lesson-tabs").isVisible()).isFalse();return null;});
            for(boolean management:List.of(true,false)){
                if(!management)fx(()->{((Button)find("lesson-backToCalendar")).fire();return null;});
                for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                    fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});Thread.sleep(150);
                    fx(()->{
                        var root=stage.getScene().getRoot();root.applyCss();root.layout();
                        Node scope=find(management?"lesson-managementPage":"lesson-tabs");assertControlsWithinWindow(scope);
                        for(Node node=scope.getParent();node!=null;node=node.getParent())if(node instanceof ScrollPane scroll){
                            scroll.setVvalue(0);root.layout();screenshot((management?"session-management-":"calendar-")+size[0]+"x"+size[1]+"-top");
                            scroll.setVvalue(1);root.layout();screenshot((management?"session-management-":"calendar-")+size[0]+"x"+size[1]+"-bottom");
                        }
                        return null;
                    });
                }
            }
        }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))w.hide();return null;});f.shutdown();Platform.exit();}
    }
    private void screenshot(String name)throws Exception{
        var image=stage.getScene().getRoot().snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<bitmap.getHeight();y++)for(int x=0;x<bitmap.getWidth();x++)bitmap.setRGB(x,y,image.getPixelReader().getArgb(x,y));
        var path=Path.of("target","phase44",name+".png");Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(bitmap,"png",path.toFile());
    }
    private void assertControlsWithinWindow(Node scope){
        for(String selector:List.of(".text-field",".text-area",".combo-box",".date-picker",".button"))for(Node node:scope.lookupAll(selector)){
            if(!node.isVisible()||!node.isManaged())continue;
            boolean inTable=false;for(Node parent=node.getParent();parent!=null;parent=parent.getParent())if(parent instanceof TableView<?>){inTable=true;break;}
            if(inTable)continue;
            var bounds=node.localToScene(node.getBoundsInLocal());assertThat(bounds.getMinX()).isGreaterThanOrEqualTo(-1);assertThat(bounds.getMaxX()).isLessThanOrEqualTo(stage.getScene().getWidth()+1);
        }
    }

}
