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
    @Test void managesContextualRosterDraftsReplacementsAndHistoryWithoutReader() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(() -> {Platform.setImplicitExit(false);ready.complete(null);});ready.get(15,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var jdbc=context.getBean(JdbcTemplate.class);var classes=context.getBean(TrainingClassService.class);var time=context.getBean(AcademicTime.class);
            var sessions=context.getBean(TrainingSessionService.class);var repository=context.getBean(TrainingSessionRepository.class);
            long teacher=context.getBean(UserRepository.class).insert("teacher-ui42","Professor gráfico",TestSupport.HASH,Role.TEACHER,true,null);
            long substitute=context.getBean(UserRepository.class).insert("substitute-ui","Professor sem turma",TestSupport.HASH,Role.TEACHER,true,null);
            jdbc.update("UPDATE app_user SET must_change_password=0 WHERE role='TEACHER'");
            var group=classes.save(new TrainingClass(null,"Turma da interface 42","","Jiu-Jitsu","Livre",null,true,null,null));classes.assignTeacher(group.id(),teacher,true);
            var student=context.getBean(StudentService.class).save(new Student(null,"Aluno da presença","","",null,null,null,true));
            var absent=context.getBean(StudentService.class).save(new Student(null,"Aluno justificado","","",null,null,null,true));
            classes.enroll(group.id(),student.id(),"");classes.enroll(group.id(),absent.id(),"");jdbc.update("UPDATE class_enrollment SET enrolled_at=?",time.now().minus(Duration.ofDays(2)).toString());
            var first=sessions.create(new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(0,0),LocalTime.of(0,1),teacher,TrainingSession.Type.EXTRAORDINARY,null,"Treino",false),Set.of());
            var second=sessions.create(new TrainingSessionService.Draft(group.id(),time.today().plusDays(1),LocalTime.of(19,0),LocalTime.of(20,0),teacher,TrainingSession.Type.EXTRAORDINARY,null,"Treino futuro",false),Set.of());
            fx(() -> {
                stage=new Stage();var scroll=new ScrollPane(context.getBean(TrainingSessionView.class).create());scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,1120,900));stage.show();calendar=table("calendar");return null;
            });idle();
            fx(()->{calendar.requestFocus();calendar.getSelectionModel().selectFirst();return null;});idle();
            fx(()->{assertThat(calendar.isFocused()).isTrue();calendar.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.DOWN,false,false,false,false));return null;});idle();
            fx(()->{assertThat(calendar.getSelectionModel().getSelectedIndex()).isEqualTo(1);assertThat(calendar.isFocused()).isTrue();return null;});
            fx(()->{assertThat(((TabPane)find("tabs")).getTabs()).hasSize(2).noneMatch(t->t.getText().equals("Frequência"));calendar.getSelectionModel().selectFirst();manage(second.id());return null;});idle();
            fx(()->{assertThat(calendar.getSelectionModel().getSelectedItem().session().id()).isEqualTo(second.id());assertThat(find("managementPage").isVisible()).isTrue();assertThat(((DatePicker)find("date")).getValue()).isEqualTo(second.date());click("backToCalendar");manage(first.id());return null;});idle();
            fx(()->{confirm("startLesson");return null;});idle();
            for(var theme:VisualTheme.values()){fx(()->{ThemeManager.current().apply(theme);return null;});
            for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                fx(()->{stage.setWidth(size[0]-225);stage.setHeight(size[1]-140);return null;});Thread.sleep(200);
                fx(()->{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                    TableView<?> roster=table("roster");assertThat(roster.getColumns()).hasSize(5);assertThat(roster.getWidth()).isLessThanOrEqualTo(stage.getScene().getWidth());
                    assertThat(roster.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar bar && bar.getOrientation()==javafx.geometry.Orientation.HORIZONTAL).map(n->(ScrollBar)n)).allMatch(bar->!bar.isVisible());
                    snapshot("session-management-"+theme.name()+"-"+size[0]+".png");
                    var scroll=(ScrollPane)stage.getScene().getRoot();scroll.setVvalue(1);scroll.applyCss();scroll.layout();
                    var viewport=scroll.lookup(".viewport");assertThat(find("closeLesson").localToScene(find("closeLesson").getBoundsInLocal()).getMaxY()).isLessThanOrEqualTo(viewport.localToScene(viewport.getBoundsInLocal()).getMaxY()+1);
                    scroll.setVvalue(0);scroll.layout();return null;});
            }
            }
            fx(()->{TableView<ClassAttendanceService.RosterRow> roster=table("roster");assertThat(roster.getItems()).allMatch(r->r.attendance()==null);
                roster.applyCss();roster.layout();
                var radio=roster.lookupAll(".radio-button").stream().filter(n->n instanceof RadioButton r&&r.getText().equals("Presente")).map(n->(RadioButton)n).findFirst().orElseThrow();radio.fire();
                chooseId("ministerChoice",substitute);fill("observations","Técnicas de defesa");fill("changes","Substituição do ministrante");
                click("saveChanges");return null;});idle();
            assertThat(repository.attendance(first.id())).hasSize(1);assertThat(repository.find(first.id()).orElseThrow().teacherId()).isEqualTo(substitute);
            var late=context.getBean(StudentService.class).save(new Student(null,"Matriculado durante a aula","","",null,null,null,true));classes.enroll(group.id(),late.id(),"");
            var optional=context.getBean(StudentService.class).save(new Student(null,"Sem presença, matrícula tardia","","",null,null,null,true));classes.enroll(group.id(),optional.id(),"");
            fx(()->{manage(first.id());return null;});idle();
            fx(()->{var rows=this.<ClassAttendanceService.RosterRow>table("roster");assertThat(rows.getItems()).hasSize(4);assertThat(rows.getItems()).filteredOn(r->r.student().id().equals(late.id())).allMatch(r->!r.requiredForAbsence());rows.scrollTo(2);return null;});
            await(()->table("roster").lookupAll(".radio-button").stream().anyMatch(n->n instanceof RadioButton r&&r.getText().equals("Presente")&&((TableRow<?>)ancestor(n,TableRow.class)).getItem() instanceof ClassAttendanceService.RosterRow row&&row.student().id().equals(late.id())));
            fx(()->{var rows=table("roster");rows.applyCss();rows.layout();snapshot("phase1-093-late-roster.png");
                var present=rows.lookupAll(".radio-button").stream().filter(n->n instanceof RadioButton r&&r.getText().equals("Presente")&&((TableRow<?>)ancestor(n,TableRow.class)).getItem() instanceof ClassAttendanceService.RosterRow row&&row.student().id().equals(late.id())).map(n->(RadioButton)n).findFirst().orElseThrow();present.fire();click("saveChanges");return null;});idle();
            fx(()->{table("roster").scrollTo(0);return null;});Thread.sleep(150);
            assertThat(repository.attendance(first.id(),late.id()).orElseThrow().exceptional()).isFalse();
            fx(()->{var roster=this.<ClassAttendanceService.RosterRow>table("roster");roster.applyCss();roster.layout();
                var button=roster.lookupAll(".button").stream().filter(n->n instanceof Button btn&&btn.getText().equals("Justificar")&&((TableRow<?>)ancestor(n,TableRow.class)).getIndex()==1).map(n->(Button)n).findFirst().orElseThrow();Platform.runLater(button::fire);return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w!=stage&&w.isShowing()&&w.getScene().lookup("#justification-reason")!=null));
            fx(()->{var window=Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene().lookup("#justification-reason")!=null).findFirst().orElseThrow();((TextArea)window.getScene().lookup("#justification-reason")).setText("Atestado apresentado");var pane=(DialogPane)window.getScene().getRoot();pane.getButtonTypes().stream().filter(t->t.getText().equals("Justificar")).findFirst().ifPresent(t->((Button)pane.lookupButton(t)).fire());return null;});
            fx(()->{click("saveChanges");return null;});idle();
            assertThat(repository.attendance(first.id(),absent.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.ABSENT);
            fx(()->{fill("observations","Rascunho protegido");Platform.runLater(()->click("backToCalendar"));return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane));
            fx(()->{var pane=(DialogPane)Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane).findFirst().orElseThrow().getScene().getRoot();var stay=pane.getButtonTypes().stream().filter(t->t.getText().equals("Permanecer")).findFirst().orElseThrow();((Button)pane.lookupButton(stay)).fire();assertThat(((TextArea)find("observations")).getText()).isEqualTo("Rascunho protegido");click("saveChanges");return null;});idle();
            fx(()->{confirm("closeLesson");return null;});idle();
            assertThat(repository.find(first.id()).orElseThrow().status()).isEqualTo(TrainingSession.Status.COMPLETED);
            assertThat(repository.attendance(first.id(),optional.id())).isEmpty();
            fx(()->{click("backToCalendar");tab(1);click("searchHistory");return null;});idle();
            fx(()->{assertThat(this.<ClassAttendanceService.HistoryRow>table("history").getItems()).hasSize(3);manage(second.id());return null;});idle();
            fx(()->{fill("sessionReason","Cancelamento solicitado");confirm("cancel");return null;});idle();
            fx(()->{click("backToCalendar");calendar.scrollTo(1);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();((Button)calendar.lookup("#lesson-replace-"+second.id())).fire();return null;});
            fx(()->{assertThat(stage.getScene().lookup("#replacementForm").isVisible()).isTrue();assertThat(find("rosterPage").isVisible()).isFalse();assertThat(stage.getScene().lookup("#replacementSummary")).isNotNull();return null;});
            context.getBean(AuthenticationService.class).login("teacher-ui42",TestSupport.PASSWORD);
            fx(()->{var scroll=new ScrollPane(context.getBean(TrainingSessionView.class).create());scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,1120,900));calendar=table("calendar");return null;});idle();
            fx(()->{assertThat(stage.getScene().lookup("#adminActions").isVisible()).isFalse();manage(first.id());return null;});idle();
            fx(()->{assertThat(find("saveChanges").isDisabled()).isTrue();return null;});
        } finally {fx(() -> {if(stage!=null)stage.close();return null;});Platform.exit();}
    }
    static javafx.scene.Node ancestor(javafx.scene.Node node,Class<?> type){for(var n=node;n!=null;n=n.getParent())if(type.isInstance(n))return n;return null;}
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
    void idle()throws Exception{await(() -> !stage.getScene().lookup("#sessions-root").isDisabled() && !AsyncAction.querying(stage.getScene().lookup("#sessions-root")));}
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
