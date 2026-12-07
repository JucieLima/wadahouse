package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.UserRepository;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.TrainingClassView;
import java.nio.file.*;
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
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.classesUiTest",matches="true")
class TrainingClassUiTest {
    @TempDir Path directory;
    private Stage stage;

    @Test void managesClassesTeachersSchedulesAndTransfersThroughJavaFxWithoutReader() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(() -> {Platform.setImplicitExit(false);ready.complete(null);});ready.get(10,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var service=context.getBean(TrainingClassService.class);
            var destination=service.save(new TrainingClass(null,"Turma Destino","","Jiu-Jitsu","Livre",3,true,null,null));
            long teacherId=context.getBean(UserRepository.class).insert("teacher-ui","Professor da interface",TestSupport.HASH,Role.TEACHER,true,null);
            var learner=context.getBean(StudentService.class).save(new Student(null,"Aluno da turma","","",null,null,null,true));
            context.getBean(StudentService.class).save(new Student(null,"Zélia visitante","","",null,null,null,true));
            fx(() -> {stage=new Stage();var scroll=new ScrollPane(context.getBean(TrainingClassView.class).create());scroll.setFitToWidth(true);
                var scene=new Scene(scroll,1100,900);scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());stage.setScene(scene);stage.show();return null;});
            idle();
            fx(() -> {click("class-new");fill("class-name","Adulto Iniciante");fill("class-modality","Jiu-Jitsu");fill("class-level","Iniciante");fill("class-capacity","2");click("class-save");return null;});
            idle();
            fx(()->{assertThat(table("class-table").getItems()).hasSize(2);assertThat(((TrainingClassService.Summary)table("class-table").getSelectionModel().getSelectedItem()).trainingClass().name()).isEqualTo("Adulto Iniciante");assertThat(text("class-selection")).contains("Adulto Iniciante");return null;});
            fx(()->{tab(0);var table=table("class-table");table.requestFocus();table.getSelectionModel().selectFirst();return null;});idle();
            fx(()->{var table=table("class-table");assertThat(table.isFocused()).isTrue();table.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.DOWN,false,false,false,false));return null;});idle();
            fx(()->{var table=table("class-table");assertThat(table.getSelectionModel().getSelectedIndex()).isEqualTo(1);assertThat(table.isFocused()).isTrue();table.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.UP,false,false,false,false));return null;});idle();
            fx(()->{var table=table("class-table");assertThat(table.getSelectionModel().getSelectedIndex()).isZero();assertThat(table.isFocused()).isTrue();stage.getScene().lookup("#class-search").requestFocus();stage.getScene().getRoot().applyCss();
                var cell=table.lookupAll(".table-cell").stream().filter(n->n instanceof TableCell<?,?> c&&c.getTableRow()!=null&&c.getTableRow().isSelected()&&!c.getText().isBlank()).map(n->(TableCell<?,?>)n).findFirst().orElseThrow();assertThat(cell.getTextFill()).isEqualTo(br.com.wadahouse.view.ThemeManager.current().theme()==br.com.wadahouse.view.VisualTheme.ORIGINAL?javafx.scene.paint.Color.WHITE:javafx.scene.paint.Color.web("#0D0D0D"));return null;});
            long sourceId=fx(() -> {
                assertThat(table("class-table").getItems()).hasSize(2);assertThat(text("class-selection")).contains("Adulto Iniciante","Vagas: 2");
                var row=(TrainingClassService.Summary)table("class-table").getSelectionModel().getSelectedItem();
                tab(1); @SuppressWarnings("unchecked") var teachers=(ComboBox<User>)stage.getScene().lookup("#class-teacher");
                teachers.setValue(teachers.getItems().stream().filter(u -> u.id()==teacherId).findFirst().orElseThrow());
                ((CheckBox)stage.getScene().lookup("#class-responsible")).setSelected(true);confirm("class-teacher-add");return row.trainingClass().id();
            });
            idle();
            fx(() -> {
                tab(2);assertThat(stage.getScene().lookup("#class-schedule-save").isDisabled()).isTrue();
                click("class-schedule-apply");return null;
            });
            feedback("Marque pelo menos um horário");
            fx(() -> {
                var time=(TextField)stage.getScene().lookup("#class-start");
                time.setText("1900");assertThat(time.getText()).isEqualTo("19:00");
                time.selectAll();time.replaceSelection("2030");assertThat(time.getText()).isEqualTo("20:30");
                time.undo();assertThat(time.getText()).isEqualTo("19:00");time.redo();assertThat(time.getText()).isEqualTo("20:30");
                time.replaceText(0,2,"18");assertThat(time.getText()).isEqualTo("18:30");
                time.selectAll();time.replaceSelection("abc");assertThat(time.getText()).isEqualTo("18:30");
                fill("class-start","99:99");fill("class-end","20:00");click("class-schedule-add");return null;
            });
            feedback("horários completos e válidos");
            fx(() -> {assertThat(table("class-teacher-table").getItems()).hasSize(1);tab(2);fill("class-start","19:00");fill("class-end","20:30");click("class-schedule-add");return null;});
            idle();
            fx(() -> {assertThat(table("class-schedule-table").getItems()).hasSize(1);fill("class-start","19:30");fill("class-end","20:00");click("class-schedule-add");return null;});
            idle();
            feedback("sobrepõe");
            fx(() -> {assertThat(text("class-message")).contains("sobrepõe");table("class-schedule-table").getSelectionModel().selectFirst();fill("class-end","20:00");confirm("class-schedule-save");return null;});
            idle();
            fx(() -> {mark(0);click("class-schedule-apply");return null;});
            feedback("Escolha a ação");
            fx(() -> {chooseAction("Editar");click("class-schedule-apply");assertThat(stage.getScene().lookup("#class-schedule-save").isDisabled()).isFalse();return null;});
            // Introduce another class timetable, with explicit fixture approval, to exercise the warning UI.
            var conflictSlot=service.currentSchedules(sourceId).getFirst();
            service.saveSchedule(null,destination.id(),java.time.DayOfWeek.MONDAY,java.time.LocalTime.of(18,30),java.time.LocalTime.of(19,30),Set.of(conflictSlot.id()));
            fx(() -> {click("class-schedule-new");fill("class-start","1800");fill("class-end","1900");click("class-schedule-add");return null;});
            answerConflict("Turma Destino",ButtonType.CANCEL);idle();
            assertThat(service.currentSchedules(sourceId)).hasSize(1);
            fx(() -> {assertThat(text("class-message")).contains("cancelada");click("class-schedule-add");return null;});
            answerConflict("Turma Destino",ButtonType.OK);idle();
            fx(() -> {assertThat(table("class-schedule-table").getItems()).hasSize(2);mark(0);mark(1);chooseAction("Editar");click("class-schedule-apply");return null;});
            feedback("apenas um horário");
            fx(() -> {chooseAction("Desativar");confirm("class-schedule-apply");return null;});idle();
            assertThat(service.currentSchedules(sourceId)).noneMatch(ClassSchedule::active);
            fx(() -> {mark(0);mark(1);chooseAction("Ativar");confirm("class-schedule-apply");return null;});
            answerConflict("Turma Destino",ButtonType.OK);idle();
            assertThat(service.currentSchedules(sourceId)).allMatch(ClassSchedule::active);
            fx(() -> {mark(0);chooseAction("Excluir");answer("class-schedule-apply",ButtonType.CANCEL);return null;});
            assertThat(service.currentSchedules(sourceId)).hasSize(2);
            fx(() -> {confirm("class-schedule-apply");return null;});idle();
            assertThat(service.currentSchedules(sourceId)).hasSize(1);
            assertThat(service.schedules(sourceId,true)).anyMatch(row -> row.deletedAt()!=null);
            fx(() -> {
                tab(3);var students=(ComboBox<?>)stage.getScene().lookup("#class-student");
                assertThat(students.isEditable()).isTrue();students.getEditor().setText("ALUNO");
                assertThat(students.getItems()).hasSize(1);assertThat(students.getValue()).isNull();
                click("class-enroll");return null;
            });
            feedback("Selecione um aluno ativo na lista de sugestões");
            assertThat(service.enrollments(sourceId,false)).isEmpty();
            fx(() -> {
                assertThat(table("class-schedule-table").getItems()).hasSize(1);tab(3);
                @SuppressWarnings("unchecked") var students=(ComboBox<Student>)stage.getScene().lookup("#class-student");students.setValue(students.getItems().getFirst());
                fill("class-enrollment-notes","Matrícula pela interface");confirm("class-enroll");return null;
            });
            idle();
            fx(() -> {
                assertThat(((ComboBox<?>)stage.getScene().lookup("#class-student")).getValue()).isEqualTo(learner);
                assertThat(table("class-enrollment-table").getItems()).hasSize(1);assertThat(text("class-selection")).contains("Vagas: 1");
                table("class-enrollment-table").getSelectionModel().selectFirst();
                @SuppressWarnings("unchecked") var target=(ComboBox<TrainingClassService.Summary>)stage.getScene().lookup("#class-transfer-target");
                target.setValue(target.getItems().stream().filter(c -> c.trainingClass().id().equals(destination.id())).findFirst().orElseThrow());
                confirm("class-transfer");return null;
            });
            idle();
            fx(() -> {
                var history=(TrainingClassService.EnrollmentDetails)table("class-enrollment-table").getItems().getFirst();
                assertThat(history.enrollment().active()).isFalse();assertThat(text("class-selection")).contains("Vagas: 2");
                tab(2);snapshot();tab(4);assertThat(table("class-week-table").getItems()).hasSize(2);
                tab(0);((CheckBox)stage.getScene().lookup("#class-active")).setSelected(false);confirm("class-save");return null;
            });
            idle();
            assertThat(service.details(destination.id()).enrolled()).isEqualTo(1);
            assertThat(service.enrollments(destination.id(),false).getFirst().student().id()).isEqualTo(learner.id());
            assertThat(service.details(sourceId).trainingClass().active()).isFalse();
            fx(() -> {tab(4);assertThat(table("class-week-table").getItems()).hasSize(1);fill("class-search","INICIANTE");click("class-refresh");return null;});
            idle();
            fx(() -> {assertThat(table("class-table").getItems()).hasSize(1);click("class-new");fill("class-name","Turma fora do filtro");click("class-save");return null;});idle();
            fx(()->{assertThat(table("class-table").getItems()).hasSize(1);assertThat(((TextField)stage.getScene().lookup("#class-search")).getText()).isEqualTo("INICIANTE");assertThat(text("class-selection")).contains("Turma fora do filtro");assertThat(((TextField)stage.getScene().lookup("#class-name")).getText()).isEqualTo("Turma fora do filtro");return null;});
        } finally {fx(() -> {if(stage!=null)stage.close();return null;});Platform.exit();}
    }
    private void snapshot() throws Exception {
        var image=stage.getScene().lookup("#classes-root").snapshot(null,null);int width=(int)image.getWidth(),height=(int)image.getHeight();
        var png=new java.awt.image.BufferedImage(width,height,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<height;y++)for(int x=0;x<width;x++)png.setRGB(x,y,image.getPixelReader().getArgb(x,y));
        javax.imageio.ImageIO.write(png,"png",Path.of("target","phase4-1-classes-ui.png").toFile());
    }
    private void tab(int index){((TabPane)stage.getScene().lookup("#class-tabs")).getSelectionModel().select(index);}
    private String text(String id){return ((Label)stage.getScene().lookup("#"+id)).getText();}
    private TableView<?> table(String id){return (TableView<?>)stage.getScene().lookup("#"+id);}
    private void fill(String id,String value){((TextField)stage.getScene().lookup("#"+id)).setText(value);}
    private void click(String id){((Button)stage.getScene().lookup("#"+id)).fire();}
    private void confirm(String id){answer(id,ButtonType.OK);}
    private void answer(String id,ButtonType answer){Platform.runLater(() -> {
        for(var window:List.copyOf(Window.getWindows()))if(window!=stage && window.isShowing() && window.getScene().getRoot() instanceof DialogPane pane)
            ((Button)pane.lookupButton(answer)).fire();
    });click(id);}
    private void mark(int index){
        @SuppressWarnings("unchecked") var t=(TableView<ClassSchedule>)stage.getScene().lookup("#class-schedule-table");
        var value=(javafx.beans.property.BooleanProperty)t.getColumns().getFirst().getCellObservableValue(index);value.set(true);
    }
    private void chooseAction(String label){
        var choice=(ComboBox<?>)stage.getScene().lookup("#class-schedule-action");
        for(int i=0;i<choice.getItems().size();i++)if(choice.getItems().get(i).toString().equals(label)){choice.getSelectionModel().select(i);return;}
        throw new AssertionError("Ação não disponível: "+label);
    }
    private void feedback(String text) throws Exception {answerModal("user-feedback",text,ButtonType.OK);}
    private void answerConflict(String text,ButtonType answer) throws Exception {answerModal("class-confirmation",text,answer);}
    private void answerModal(String id,String text,ButtonType answer) throws Exception {
        await(() -> Window.getWindows().stream().anyMatch(w -> w!=stage && w.isShowing() && w.getScene().getRoot() instanceof DialogPane pane && id.equals(pane.getId())));
        fx(() -> {
            var window=Window.getWindows().stream().filter(w -> w!=stage && w.isShowing() && w.getScene().getRoot() instanceof DialogPane pane && id.equals(pane.getId())).findFirst().orElseThrow();
            var pane=(DialogPane)window.getScene().getRoot();assertThat(pane.getContentText()).contains(text);((Button)pane.lookupButton(answer)).fire();return null;
        });
    }
    private void idle() throws Exception {await(() -> !stage.getScene().lookup("#classes-root").isDisabled() && !br.com.wadahouse.view.AsyncAction.querying(stage.getScene().lookup("#classes-root")));}
    private void await(BooleanSupplier condition) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        while(!fx(condition::getAsBoolean)){if(System.nanoTime()>deadline)throw new AssertionError("Interface não concluiu a operação.");Thread.sleep(40);}
    }
    private <T>T fx(Callable<T> action) throws Exception {var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
}
