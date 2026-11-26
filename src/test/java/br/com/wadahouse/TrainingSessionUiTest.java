package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.view.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.sessionsUiTest",matches="true")
class TrainingSessionUiTest {
    @TempDir Path directory;
    Stage stage;
    TableView<TrainingSessionService.Listed> calendar;
    @Test void managesCalendarManualAttendanceCorrectionsClosingAndHistoryWithoutReader() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(() -> {Platform.setImplicitExit(false);ready.complete(null);});ready.get(15,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var jdbc=context.getBean(JdbcTemplate.class);var classes=context.getBean(TrainingClassService.class);var time=context.getBean(AcademicTime.class);
            long teacher=context.getBean(UserRepository.class).insert("teacher-ui42","Professor gráfico",TestSupport.HASH,Role.TEACHER,true,null);
            jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",teacher);
            var group=classes.save(new TrainingClass(null,"Turma da interface 42","","Jiu-Jitsu","Livre",null,true,null,null));classes.assignTeacher(group.id(),teacher,true);
            var student=context.getBean(StudentService.class).save(new Student(null,"Aluno da presença","","",null,null,null,true));
            classes.enroll(group.id(),student.id(),"");jdbc.update("UPDATE class_enrollment SET enrolled_at=?",time.now().minus(Duration.ofDays(2)).toString());
            LocalDate tomorrow=time.today().plusDays(1);classes.saveSchedule(null,group.id(),tomorrow.getDayOfWeek(),LocalTime.of(19,0),LocalTime.of(20,0));
            fx(() -> {
                stage=new Stage();stage.setScene(new Scene(context.getBean(TrainingSessionView.class).create(),1120,900));stage.show();
                calendar=table("calendar");return null;
            });idle();
            fx(() -> {choose("classFilter",group);confirm("generate");return null;});idle();feedback("criada(s)");
            fx(() -> {
                var tabs=(TabPane)stage.getScene().lookup("#lesson-tabs");
                assertThat(tabs.getTabs()).hasSize(3);assertThat(tabs.getTabs()).noneMatch(t -> t.getText().equals("Gestão da aula"));
                assertThat(find("managementPage").isVisible()).isFalse();snapshot("session-management-calendar.png");
                calendar.getSelectionModel().selectFirst();return null;
            });idle();
            long target=fx(() -> calendar.getItems().get(1).session().id());
            fx(() -> {manage(target);return null;});idle();
            fx(() -> {
                assertThat(calendar.getSelectionModel().getSelectedItem().session().id()).isEqualTo(target);
                assertThat(find("managementPage").isVisible()).isTrue();assertThat(stage.getScene().lookup("#lesson-tabs").isVisible()).isFalse();
                assertThat(((DatePicker)find("date")).getValue()).isEqualTo(calendar.getSelectionModel().getSelectedItem().session().date());snapshot("session-management-page.png");
                click("backToCalendar");assertThat(find("managementPage").isManaged()).isFalse();
                assertThat(stage.getScene().lookup("#lesson-tabs").isVisible()).isTrue();
                click("fresh");assertThat(find("managementPage").isVisible()).isTrue();choose("classChoice",group);chooseId("teacherChoice",teacher);
                ((DatePicker)find("date")).setValue(time.today());fill("start","0000");fill("end","0001");fill("sessionReason","Treino extraordinário autorizado");confirm("create");return null;});idle();
            fx(() -> {assertThat(((Label)find("selection")).getText()).contains("Turma da interface");confirm("startLesson");return null;});idle();
            fx(() -> {tab(1);choose("pupil",student);fill("attendanceReason","");confirm("record");return null;});idle();feedback("justificativa");
            fx(() -> {choose("pupil",student);fill("attendanceReason","Aluno confirmado em aula");confirm("record");return null;});idle();
            fx(() -> {TableView<ClassAttendanceService.RosterRow> roster=table("roster");assertThat(roster.getItems().getFirst().attendance().status()).isEqualTo(ClassAttendance.Status.PRESENT);
                roster.getSelectionModel().selectFirst();choose("attendanceStatus",ClassAttendance.Status.ABSENT);fill("attendanceReason","Correção conferida em lista");confirm("correct");return null;});idle();
            fx(() -> {TableView<ClassAttendanceService.RosterRow> roster=table("roster");assertThat(roster.getItems().getFirst().attendance().status()).isEqualTo(ClassAttendance.Status.ABSENT);
                manage(calendar.getSelectionModel().getSelectedItem().session().id());return null;});idle();
            fx(() -> {fill("sessionReason","Encerramento conferido");click("closeLesson");return null;});
            modal("session-confirmation","Presenças:",ButtonType.OK);idle();
            fx(() -> {tab(2);click("searchHistory");return null;});idle();
            fx(() -> {TableView<ClassAttendanceService.HistoryRow> history=table("history");assertThat(history.getItems()).hasSize(1);assertThat(((Label)find("indicators")).getText()).contains("Denominador: 1");
                assertThat(this.<AcademicEvent>table("events").getItems()).extracting(AcademicEvent::action).contains("CORRECTED","COMPLETED");snapshot();return null;});
            long cancelled=fx(() -> calendar.getItems().stream().filter(r -> r.session().status()==TrainingSession.Status.SCHEDULED).findFirst().orElseThrow().session().id());
            fx(() -> {manage(cancelled);return null;});idle();
            fx(() -> {fill("sessionReason","Cancelamento solicitado pelo gestor");confirm("cancel");return null;});idle();
            fx(() -> {
                assertThat(calendar.getSelectionModel().getSelectedItem().session().status()).isEqualTo(TrainingSession.Status.CANCELLED);
                click("backToCalendar");click("prepareReplacement");assertThat(find("managementPage").isVisible()).isTrue();return null;
            });
            // Live permissions: teacher sees only own classes and no admin corrections.
            context.getBean(AuthenticationService.class).login("teacher-ui42",TestSupport.PASSWORD);
            fx(() -> {stage.setScene(new Scene(context.getBean(TrainingSessionView.class).create(),1120,900));calendar=table("calendar");return null;});idle();
            fx(() -> {assertThat(calendar.getItems()).isNotEmpty();calendar.getSelectionModel().selectFirst();return null;});idle();
            fx(() -> {manage(calendar.getItems().getFirst().session().id());return null;});idle();
            fx(() -> {
                assertThat(stage.getScene().lookup("#managementForm").isVisible()).isFalse();
                tab(1);assertThat(find("correct").isVisible()).isFalse();assertThat(find("historical").isVisible()).isFalse();return null;
            });
        } finally {fx(() -> {if(stage!=null)stage.close();return null;});Platform.exit();}
    }
    javafx.scene.Node find(String id){return stage.getScene().lookup("#lesson-"+id);}
    @SuppressWarnings("unchecked") <T>TableView<T> table(String id){return (TableView<T>)find(id);}
    @SuppressWarnings("unchecked") <T>void choose(String id,T value){((ComboBox<T>)find(id)).setValue(value);}
    void chooseId(String id,long user){@SuppressWarnings("unchecked") var combo=(ComboBox<User>)find(id);combo.setValue(combo.getItems().stream().filter(u -> u.id()==user).findFirst().orElseThrow());}
    void fill(String id,String value){((TextInputControl)find(id)).setText(value);}
    void click(String id){((Button)find(id)).fire();}
    void tab(int index){if(find("managementPage").isVisible())click("backToCalendar");((TabPane)stage.getScene().lookup("#lesson-tabs")).getSelectionModel().select(index);}
    void manage(long id){
        tab(0);
        int index=-1;for(int i=0;i<calendar.getItems().size();i++)if(calendar.getItems().get(i).session().id()==id){index=i;break;}
        assertThat(index).isNotNegative();calendar.scrollTo(index);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
        var button=(Button)calendar.lookup("#lesson-manage-"+id);assertThat(button).isNotNull();button.fire();
    }
    void confirm(String id){Platform.runLater(() -> {for(var window:List.copyOf(Window.getWindows()))if(window!=stage && window.isShowing() && window.getScene().getRoot() instanceof DialogPane pane)((Button)pane.lookupButton(ButtonType.OK)).fire();});click(id);}
    void idle()throws Exception{await(() -> !stage.getScene().lookup("#sessions-root").isDisabled());}
    void feedback(String text)throws Exception{modal("user-feedback",text,ButtonType.OK);}
    void modal(String id,String text,ButtonType answer)throws Exception {
        await(() -> Window.getWindows().stream().anyMatch(w -> w!=stage && w.isShowing() && w.getScene().getRoot() instanceof DialogPane p && id.equals(p.getId())));
        fx(() -> {var window=Window.getWindows().stream().filter(w -> w!=stage && w.isShowing() && w.getScene().getRoot() instanceof DialogPane p && id.equals(p.getId())).findFirst().orElseThrow();var pane=(DialogPane)window.getScene().getRoot();assertThat(pane.getContentText()).contains(text);((Button)pane.lookupButton(answer)).fire();return null;});
    }
    void await(BooleanSupplier condition)throws Exception{long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>deadline)throw new AssertionError("Interface não concluiu a operação");Thread.sleep(40);}}
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(25,TimeUnit.SECONDS);}
    void snapshot()throws Exception {snapshot("phase4-2-sessions-ui.png");}
    void snapshot(String file)throws Exception {var image=stage.getScene().getRoot().snapshot(null,null);var png=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);for(int y=0;y<png.getHeight();y++)for(int x=0;x<png.getWidth();x++)png.setRGB(x,y,image.getPixelReader().getArgb(x,y));javax.imageio.ImageIO.write(png,"png",Path.of("target",file).toFile());}
}
