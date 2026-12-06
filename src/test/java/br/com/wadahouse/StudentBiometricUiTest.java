package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Own JVM, fake reader and isolated SQLite/key; no native SDK or physical equipment. */
@EnabledIfSystemProperty(named="wadahouse.biometricUiTest",matches="true")
class StudentBiometricUiTest {
    @TempDir Path directory;
    private Stage stage;
    private br.com.wadahouse.controller.MainController mainController;
    private final Path images=Path.of("target/student-biometric-ui");
    private final BlockingQueue<CompletableFuture<BiometricReader.Sample>> captures=new LinkedBlockingQueue<>();
    private final AtomicReference<CompletableFuture<BiometricReader.Sample>> pending=new AtomicReference<>();
    private final AtomicReference<CompletableFuture<Void>> saveGate=new AtomicReference<>(new CompletableFuture<>());
    private final AtomicReference<CompletableFuture<Void>> conventional=new AtomicReference<>();
    private final AtomicBoolean rejectB=new AtomicBoolean(true);
    private final Map<Long,String> device=new ConcurrentHashMap<>(Map.of(900001L,"QQ==",900002L,"QQ==",900003L,"QQ==",900004L,"QQ==",900005L,"QQ=="));
    @Test void contextTabsRowActionsModalStatesAndNotificationSemantics() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        TestSupport.biometricKey(directory);
        try(var context=TestSupport.start(directory)){
            context.getBean(JdbcTemplate.class).update("UPDATE app_user SET name='Operador de teste' WHERE username='jucie'");
            TestSupport.loginDeveloper(context);
            context.getBean(BiometricAttendanceMonitor.class).stop().get(5,TimeUnit.SECONDS);
            context.getBean(SoundService.class).saved(new SoundPreferences.Saved(new SoundPreferences(false,50)));
            var students=context.getBean(StudentService.class);
            var luisa=students.save(new Student(null,"Luísa Oliveira — teste","","",null,Belt.BLUE,null,true));
            var marcos=students.save(new Student(null,"Marcos Gomes — teste","","",null,Belt.PURPLE,null,true));
            for(int i=1;i<=3;i++)students.save(new Student(null,"Aluno fictício "+i,"","",null,Belt.WHITE,null,true));
            var reader=mock(BiometricReader.class);
            when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
            when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("Leitor de teste","teste","TESTE-UI")));
            when(reader.templateIds()).thenAnswer(i->CompletableFuture.completedFuture(Set.copyOf(device.keySet())));
            when(reader.diagnostics()).thenReturn(Map.of("Porta serial","COM_TEST","SDK","Simulado"));
            when(reader.templateCompatibility()).thenReturn(CompletableFuture.completedFuture("TEST"));
            when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture(device.get(i.getArgument(0))));
            when(reader.supportsManagedEnrollment()).thenReturn(true);
            when(reader.sensorFree()).thenReturn(CompletableFuture.completedFuture(true));
            when(reader.captureSample()).thenAnswer(i->{var f=new CompletableFuture<BiometricReader.Sample>();pending.set(f);captures.add(f);return f;});
            when(reader.matches(anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(!("Qg==".equals(i.getArgument(1))&&rejectB.compareAndSet(true,false))));
            when(reader.merge(anyString(),anyString(),anyString())).thenReturn(CompletableFuture.completedFuture("TQ=="));
            when(reader.saveNewTemplate(anyLong(),anyString())).thenAnswer(i->{device.put(i.getArgument(0),i.getArgument(1));return saveGate.get();});
            when(reader.matchesById(anyLong(),anyString())).thenReturn(CompletableFuture.completedFuture(true));
            when(reader.enroll(anyLong())).thenAnswer(i->{var f=new CompletableFuture<Void>();conventional.set(f);return f;});
            when(reader.cancelCapture()).thenAnswer(i->{
                var f=pending.get();if(f!=null&&!f.isDone())f.completeExceptionally(new BiometricException(BiometricException.Reason.CANCELED,"capture","ERROR_CAPTURE_CANCELED"));
                var old=conventional.get();if(old!=null&&!old.isDone())old.completeExceptionally(new BiometricException(BiometricException.Reason.CANCELED,"capture","ERROR_CAPTURE_CANCELED"));
                return CompletableFuture.completedFuture(null);
            });
            when(reader.deleteTemplate(anyLong())).thenAnswer(i->{device.remove(i.getArgument(0));return CompletableFuture.completedFuture(null);});
            context.getBeanFactory().registerSingleton("studentUiFakeReader",reader);
            var notifications=context.getBean(BiometricNotificationService.class);
            notifications.add("Falha na operação","Captura cancelada. ERROR_CAPTURE_CANCELED");
            notifications.add("Falha na operação","Houve uma falha de comunicação. ERROR_COMM_USB");
            for(int i=1;i<=3;i++)notifications.add("Informação de teste","Ocorrência fictícia "+i);
            fx(()->{
                var loader=new FXMLLoader(getClass().getResource("/fxml/main-window.fxml"));loader.setControllerFactory(context::getBean);
                stage=new Stage();stage.setScene(new Scene(loader.load(),1366,768));mainController=loader.getController();ThemeManager.current().watch(stage.getScene());stage.show();
                ((ToggleButton)node("nav-students")).fire();return null;
            });idle();
            fx(()->{assertThat(text("student-context-name")).contains("Nenhum aluno");select(luisa.id());return null;});
            // Switching tabs preserves the form instance and draft, and the fixed header never moves.
            fx(()->{((TextField)node("student-phone")).setText("rascunho preservado");tab("Cadastro Biométrico");return null;});idle();
            fx(()->{assertThat(text("student-context-name")).isEqualTo(luisa.fullName());tab("Dados do aluno");assertThat(((TextField)node("student-phone")).getText()).isEqualTo("rascunho preservado");return null;});
            fx(()->{select(marcos.id());return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w.getScene().getRoot() instanceof DialogPane p&&"Cadastro não salvo".equals(((Stage)w).getTitle())));
            fx(()->{answer("Continuar editando");assertThat(text("student-context-name")).isEqualTo(luisa.fullName());return null;});
            await(()->((Student)table("student-table").getSelectionModel().getSelectedItem()).id().equals(luisa.id()));
            fx(()->{select(marcos.id());return null;});await(()->Window.getWindows().stream().anyMatch(w->w.getScene().getRoot() instanceof DialogPane));
            fx(()->{answer("Descartar");return null;});
            await(()->text("student-context-name").equals(marcos.fullName()));
            fx(()->{assertThat(((TextField)node("student-phone")).getText()).isEmpty();select(luisa.id());tab("Cadastro Biométrico");return null;});idle();
            for(var theme:VisualTheme.values()){
                fx(()->{ThemeManager.current().apply(theme);return null;});
                for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                    fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});
                    await(()->stage.getScene().getWidth()<=size[0]&&stage.getScene().getWidth()>size[0]-35);
                    settleLayout();
                    fx(()->{
                        stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                        assertThat(((javafx.scene.layout.Region)node("student-search")).getHeight()).isEqualTo(40);
                        assertThat(((javafx.scene.layout.Region)node("student-search-submit")).getHeight()).isEqualTo(40);
                        assertThat(((javafx.scene.layout.Region)node("student-filter")).getHeight()).isEqualTo(40);
                        assertThat(node("student-search").localToScene(0,0).getY()).isEqualTo(node("student-search-submit").localToScene(0,0).getY());
                        assertThat(node("real-biometric-finger").localToScene(0,0).getY()).isEqualTo(node("real-biometric-enroll").localToScene(0,0).getY());
                        assertThat(table("student-table").getHeight()).isBetween(250.0,270.0);
                        double y=node("student-context-name").localToScene(0,0).getY();
                        for(String title:List.of("Dados do aluno","Cadastro Biométrico","Notificações biométricas")){
                            tab(title);stage.getScene().getRoot().layout();
                            assertThat(text("student-context-name")).isEqualTo(luisa.fullName());assertThat(node("student-context-name").localToScene(0,0).getY()).isEqualTo(y);
                            assertThat(node("student-context-name").localToScene(0,0).getY()).isBetween(0.0,stage.getScene().getHeight());
                        }
                        tab("Cadastro Biométrico");
                        if(theme==VisualTheme.KIMURA_WADA&&size[0]==1366){tab("Dados do aluno");stage.getScene().getRoot().layout();screenshot(stage.getScene().getRoot(),"students-data");tab("Cadastro Biométrico");stage.getScene().getRoot().layout();}
                        assertThat(node("real-biometric-panel").getBoundsInLocal().getWidth()).isLessThanOrEqualTo(stage.getScene().getWidth());
                        screenshot(stage.getScene().getRoot(),"students-"+theme.name()+"-"+size[0]+"x"+size[1]);return null;
                    });
                    fx(()->{((TitledPane)node("biometric-global-inventory")).setExpanded(true);return null;});settleLayout();
                    fx(()->{
                        fiveRows("student-table");fiveRows("real-biometric-device-table");
                        double contextY=node("student-context-name").localToScene(0,0).getY();scrollBio(1);
                        assertThat(node("student-context-name").localToScene(0,0).getY()).isEqualTo(contextY);
                        assertOnPage("real-biometric-device-table");screenshot(stage.getScene().getRoot(),"inventory-"+theme.name()+"-"+size[0]);tab("Notificações biométricas");return null;
                    });settleLayout();
                    fx(()->{((ScrollPane)node("student-workspace-scroll")).setVvalue(1);stage.getScene().getRoot().layout();fiveRows("biometric-notifications");screenshot(stage.getScene().getRoot(),"notifications-"+theme.name()+"-"+size[0]);tab("Cadastro Biométrico");((ScrollPane)node("student-workspace-scroll")).setVvalue(0);return null;});settleLayout();
                }
            }
            fx(()->{ThemeManager.current().apply(VisualTheme.KIMURA_WADA);stage.setWidth(1366);stage.setHeight(768);tab("Cadastro Biométrico");((ComboBox<String>)node("real-biometric-finger")).setValue("Indicador direito");((TitledPane)node("biometric-global-inventory")).setExpanded(true);return null;});
            fx(()->{scrollBio(1);screenshot(stage.getScene().getRoot(),"students-biometric-row-actions");return null;});
            long before=notifications.list().size();
            fx(()->{confirmAndClick("biometric-link-900001");return null;});feedback("Digital vinculada");idle();
            await(()->notifications.list().size()==before+1);
            // Explicit confer/automatic post-mutation refresh must not produce duplicate outcomes.
            fx(()->{click("real-biometric-refresh");return null;});idle();assertThat(notifications.list()).hasSize((int)before+1);
            // Render-only fixture: exercise five fingerprint rows without creating extra templates or links.
            var originalRows=fx(()->new ArrayList<>(table("real-biometric-table").getItems()));
            fx(()->{setRows(table("real-biometric-table"),Collections.nCopies(5,originalRows.getFirst()));return null;});settleLayout();
            fx(()->{fiveRows("real-biometric-table");((ScrollPane)node("student-workspace-scroll")).setVvalue(.65);stage.getScene().getRoot().layout();screenshot(stage.getScene().getRoot(),"fingerprints-five-render-fixture");setRows(table("real-biometric-table"),originalRows);return null;});settleLayout();
            fx(()->{assertThat(table("real-biometric-table").getItems()).hasSize(1);select(marcos.id());return null;});
            await(()->table("real-biometric-table").getItems().isEmpty());
            fx(()->{assertThat(text("real-biometric-selected-student")).contains(marcos.fullName());select(luisa.id());return null;});
            await(()->table("real-biometric-table").getItems().size()==1);
            var studentController=org.springframework.test.util.ReflectionTestUtils.getField(mainController,"studentController");
            var bioController=org.springframework.test.util.ReflectionTestUtils.getField(studentController,"biometricSectionController");
            var realService=context.getBean(StudentBiometricService.class);var delayedService=spy(realService);
            var delay=new AtomicBoolean(true);var entered=new CountDownLatch(1);var release=new CompletableFuture<Void>();
            doAnswer(i->{if((long)i.getArgument(0)==luisa.id()&&delay.compareAndSet(true,false)){entered.countDown();release.get(5,TimeUnit.SECONDS);}return i.callRealMethod();}).when(delayedService).list(anyLong());
            org.springframework.test.util.ReflectionTestUtils.setField(bioController,"service",delayedService);
            fx(()->{select(marcos.id());return null;});await(()->table("real-biometric-table").getItems().isEmpty());
            fx(()->{select(luisa.id());return null;});assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
            fx(()->{select(marcos.id());return null;});release.complete(null);Thread.sleep(200);
            fx(()->{assertThat(table("real-biometric-table").getItems()).isEmpty();assertThat(text("student-context-name")).isEqualTo(marcos.fullName());select(luisa.id());return null;});
            await(()->table("real-biometric-table").getItems().size()==1);
            org.springframework.test.util.ReflectionTestUtils.setField(bioController,"service",realService);
            fx(()->{confirmAndClick("biometric-unlink-900001");return null;});feedback("Vínculo removido");idle();assertThat(device).containsKey(900001L);
            // Managed dialog: actual mocked operation events, rejection, restart and protected save.
            fx(()->{((ComboBox<String>)node("real-biometric-finger")).setValue("Indicador direito");confirmAndClick("real-biometric-enroll");return null;});awaitDecision();
            fx(()->{
                assertThat(text("enrollment-student-name")).isEqualTo(luisa.fullName());assertThat(text("enrollment-finger-name")).contains("Indicador direito");assertThat(node("student-table").isDisabled()).isTrue();
                var button=node("real-biometric-enrollment-continue");button.requestFocus();assertThat(button.isFocused()).isTrue();
                javafx.event.Event.fireEvent(button,new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.TAB,false,false,false,false));
                assertThat(node("real-biometric-cancel").isFocused()).isTrue();
                javafx.event.Event.fireEvent(node("real-biometric-cancel"),new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.TAB,true,false,false,false));
                assertThat(button.isFocused()).isTrue();indicator(0);snapshotDialog("capture-0");return null;
            });
            capture("QQ==");awaitDecision();fx(()->{indicator(1);snapshotDialog("capture-1");click("real-biometric-enrollment-restart");return null;});await(()->text("enrollment-capture-count").startsWith("0 de 4"));
            fx(()->{indicator(0);snapshotDialog("capture-restarted");return null;});
            capture("QQ==");awaitDecision();capture("Qg==");awaitDecision();
            fx(()->{indicator(1);assertThat(text("real-biometric-enrollment-notice")).contains("Amostra diferente");snapshotDialog("capture-rejected");return null;});
            capture("Qg==");awaitDecision();fx(()->{indicator(2);snapshotDialog("capture-2");return null;});
            capture("Qw==");awaitDecision();fx(()->{indicator(3);assertThat(text("real-biometric-enrollment-step")).contains("Validação final");snapshotDialog("capture-3");return null;});
            capture("RA==");await(()->node("real-biometric-cancel").isDisabled());
            fx(()->{indicator(4);assertThat(text("real-biometric-enrollment-step")).contains("Gravando");var w=dialogWindow();w.fireEvent(new WindowEvent(w,WindowEvent.WINDOW_CLOSE_REQUEST));assertThat(w.isShowing()).isTrue();snapshotDialog("capture-4-saving");return null;});
            saveGate.get().complete(null);await(()->text("real-biometric-enrollment-step").equals("Cadastro concluído"));
            fx(()->{assertThat(node("enrollment-close").getStyleClass()).contains("primary-button");assertThat(node("real-biometric-enrollment-step").getStyleClass()).contains("enrollment-confirmed");snapshotDialog("capture-completed");click("enrollment-close");return null;});idle();
            long enrolled=context.getBean(StudentBiometricService.class).list(luisa.id()).getFirst().association().templateId();
            // Row action owns its record; a refresh may follow but emits only one deletion notification.
            int count=notifications.list().size();fx(()->{((TitledPane)node("biometric-global-inventory")).setExpanded(true);table("real-biometric-device-table").scrollTo(table("real-biometric-device-table").getItems().size()-1);return null;});settleLayout();fx(()->{confirmAndClick("biometric-delete-"+enrolled);return null;});feedback("Digital excluída");idle();
            await(()->notifications.list().size()==count+1);assertThat(device).doesNotContainKey(enrolled).containsKey(900001L);
            // Conventional progress is unavailable, and a voluntary window close is a cancellation.
            context.getBean(AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.CONVENTIONAL);
            fx(()->{confirmAndClick("real-biometric-enroll");return null;});await(()->conventional.get()!=null);
            fx(()->{assertThat(node("enrollment-capture-indicators").isVisible()).isFalse();snapshotDialog("capture-conventional");var w=dialogWindow();w.fireEvent(new WindowEvent(w,WindowEvent.WINDOW_CLOSE_REQUEST));return null;});
            await(()->!node("enrollment-close").isDisabled()&&node("enrollment-close").isVisible());fx(()->{click("enrollment-close");return null;});idle();
            await(()->notifications.list().stream().anyMatch(n->n.type().equals("Cancelamento")));
            fx(()->{tab("Notificações biométricas");return null;});
            await(()->table("biometric-notifications").getItems().size()>=3);
            fx(()->{((ComboBox<BiometricNotificationService.Category>)node("biometric-notification-filter")).setValue(BiometricNotificationService.Category.CANCELED);return null;});
            fx(()->{assertThat(table("biometric-notifications").getItems()).allMatch(n->BiometricNotificationService.category((BiometricNotificationRepository.Notification)n)==BiometricNotificationService.Category.CANCELED);screenshot(stage.getScene().getRoot(),"notifications-cancellations");return null;});
            assertThat(notifications.list()).anyMatch(n->n.type().equals("Falha na operação")&&n.details().contains("ERROR_CAPTURE_CANCELED"));
            fx(()->{Platform.runLater(()->notificationButton("Ver detalhes").fire());return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w.getScene().getRoot() instanceof DialogPane p&&p.getContent() instanceof TextArea));
            fx(()->{var p=(DialogPane)Window.getWindows().stream().filter(w->w.getScene().getRoot() instanceof DialogPane d&&d.getContent() instanceof TextArea).findFirst().orElseThrow().getScene().getRoot();assertThat(((TextArea)p.getContent()).getText()).contains("Tipo registrado:","CAPTURE_CANCELED");answer("OK");notificationButton("Excluir").fire();return null;});
            await(()->!table("biometric-notifications").isDisabled());
            // Pending write: four green captures are not a declaration of final success.
            int pendingBefore=context.getBean(StudentBiometricService.class).pending().size();
            context.getBean(AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.MANAGED);saveGate.set(new CompletableFuture<>());
            fx(()->{tab("Cadastro Biométrico");confirmAndClick("real-biometric-enroll");return null;});awaitDecision();
            for(String value:List.of("QQ==","Qg==","Qw==")){capture(value);awaitDecision();}capture("RA==");
            await(()->node("real-biometric-cancel").isDisabled());saveGate.get().completeExceptionally(new BiometricException(BiometricException.Reason.COMMUNICATION,"save","ERROR_COMM_USB"));
            await(()->text("real-biometric-enrollment-step").equals("Cadastro não concluído"));
            fx(()->{indicator(4);assertThat(node("enrollment-close").getStyleClass()).doesNotContain("primary-button");assertThat(text("real-biometric-enrollment-notice")).contains("vínculo");snapshotDialog("capture-pending");click("enrollment-close");return null;});idle();
            assertThat(context.getBean(StudentBiometricService.class).pending()).hasSize(pendingBefore+1);
            fx(()->{tab("Notificações biométricas");((ComboBox<BiometricNotificationService.Category>)node("biometric-notification-filter")).setValue(BiometricNotificationService.Category.ALL);return null;});
            await(()->!table("biometric-notifications").isDisabled()&&table("biometric-notifications").getItems().size()==notifications.list().size());
            fx(()->{screenshot(stage.getScene().getRoot(),"notifications-all");confirmAndClick("biometric-clear-notifications");return null;});await(()->table("biometric-notifications").getItems().isEmpty());
            assertThat(context.getBean(StudentBiometricService.class).pending()).hasSize(pendingBefore+1);
            fx(()->{tab("Dados do aluno");((TextField)node("student-phone")).setText("rascunho antes de inativar");click("student-deactivate");return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w.getScene().getRoot() instanceof DialogPane));
            fx(()->{answer("Continuar editando");assertThat(((TextField)node("student-phone")).getText()).isEqualTo("rascunho antes de inativar");return null;});
            assertThat(students.search("Luísa",true)).hasSize(1);
            verify(reader,never()).identify();
        }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))w.hide();return null;});Platform.exit();}
    }
    @SuppressWarnings({"rawtypes","unchecked"}) private void setRows(TableView table,List rows){table.getItems().setAll(rows);}
    private void assertOnPage(String id){
        var viewport=((ScrollPane)node("student-workspace-scroll")).lookup(".viewport");var available=viewport.localToScene(viewport.getBoundsInLocal());var table=node(id);var bounds=table.localToScene(table.getBoundsInLocal());
        assertThat(bounds.getMinY()).as(id+" top visible").isGreaterThanOrEqualTo(available.getMinY()-.5);
        assertThat(bounds.getMaxY()).as(id+" bottom visible").isLessThanOrEqualTo(available.getMaxY()+.5);
    }
    private void fiveRows(String id){
        var table=table(id);assertThat(table.getItems().size()).isGreaterThanOrEqualTo(5);assertThat(table.getHeight()).isBetween(250.0,275.0);
        var clip=table.lookup(".clipped-container");assertThat(clip).isNotNull();var bounds=clip.localToScene(clip.getBoundsInLocal());
        long complete=table.lookupAll(".table-row-cell").stream().filter(n->n instanceof TableRow<?> r&&!r.isEmpty()).filter(n->{var b=n.localToScene(n.getBoundsInLocal());return b.getMinY()>=bounds.getMinY()-.5&&b.getMaxY()<=bounds.getMaxY()+.5;}).count();
        assertThat(complete).as(id+" complete rows").isGreaterThanOrEqualTo(5);
    }
    private void settleLayout() throws Exception {for(int i=0;i<4;i++){Thread.sleep(60);fx(()->{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();return null;});}}
    private void indicator(int accepted){
        assertThat(((ProgressBar)node("real-biometric-enrollment-bar")).getProgress()).isEqualTo(accepted/4.0);
        for(int i=1;i<=4;i++)assertThat(node("enrollment-sample-"+i).getStyleClass().contains("capture-accepted")).isEqualTo(i<=accepted);
    }
    private void capture(String template) throws Exception {fx(()->{click("real-biometric-enrollment-continue");return null;});var f=captures.poll(5,TimeUnit.SECONDS);assertThat(f).isNotNull();f.complete(new BiometricReader.Sample(template,80));}
    private void awaitDecision() throws Exception {await(()->!node("real-biometric-enrollment-continue").isDisabled());}
    private void idle() throws Exception {await(()->!node("students-root").isDisabled()&&!node("student-table").isDisabled());}
    private void tab(String title){var pane=(TabPane)node("student-tabs");pane.getSelectionModel().select(pane.getTabs().stream().filter(t->t.getText().equals(title)).findFirst().orElseThrow());}
    @SuppressWarnings("unchecked") private void select(long id){var table=(TableView<Student>)node("student-table");table.getSelectionModel().select(table.getItems().stream().filter(s->s.id()==id).findFirst().orElseThrow());}
    private TableView<?> table(String id){return (TableView<?>)node(id);}
    private Node node(String id){for(var w:Window.getWindows()){if(w.getScene()!=null){var n=w.getScene().lookup("#"+id);if(n!=null)return n;}}throw new AssertionError("Controle ausente: "+id);}
    private String text(String id){return ((Label)node(id)).getText();}
    private void click(String id){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();((Button)node(id)).fire();}
    private Button notificationButton(String title){return table("biometric-notifications").lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals(title)).map(n->(Button)n).findFirst().orElseThrow();}
    private void scrollBio(double value){var scroll=(ScrollPane)node("student-workspace-scroll");scroll.setVvalue(value);scroll.layout();}

    private void confirmAndClick(String id){Platform.runLater(()->answer("OK"));click(id);}
    private void answer(String title){for(var w:List.copyOf(Window.getWindows()))if(w.getScene().getRoot() instanceof DialogPane p){var type=p.getButtonTypes().stream().filter(b->b.getText().equals(title)).findFirst();if(type.isPresent()){((Button)p.lookupButton(type.get())).fire();return;}}throw new AssertionError("Resposta ausente: "+title);}
    private void feedback(String title) throws Exception {await(()->Window.getWindows().stream().anyMatch(w->w.getScene().getRoot() instanceof DialogPane p&&p.getHeaderText()!=null&&p.getHeaderText().contains(title)));fx(()->{answer("OK");return null;});}
    private Stage dialogWindow(){return (Stage)node("biometric-enrollment-dialog").getScene().getWindow();}
    private void snapshotDialog(String name) throws Exception {screenshot(dialogWindow().getScene().getRoot(),name);}
    private void screenshot(Node node,String name) throws Exception {
        Files.createDirectories(images);var img=node.snapshot(null,null);var out=new java.awt.image.BufferedImage((int)img.getWidth(),(int)img.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,img.getPixelReader().getArgb(x,y));
        javax.imageio.ImageIO.write(out,"png",images.resolve(name+".png").toFile());
    }
    private void await(BooleanSupplier condition) throws Exception {long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>limit)throw new AssertionError("Estado esperado não chegou");Thread.sleep(40);}}
    private <T>T fx(Callable<T> action) throws Exception {var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(30,TimeUnit.SECONDS);}
}
