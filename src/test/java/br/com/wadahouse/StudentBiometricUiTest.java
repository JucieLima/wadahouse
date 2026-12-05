package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import br.com.wadahouse.view.StudentView;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Run in its own Maven invocation: JavaFX cannot restart after Platform.exit(). */
@EnabledIfSystemProperty(named = "wadahouse.biometricUiTest", matches = "true")
class StudentBiometricUiTest {
    @TempDir Path directory;
    private Stage stage;

    @Test void linksIdentifiesUnlinksAndCancelsWithoutHardware() throws Exception {
        var ready = new CompletableFuture<Void>();
        Platform.startup(() -> { Platform.setImplicitExit(false); ready.complete(null); });
        ready.get(20, TimeUnit.SECONDS);
        TestSupport.biometricKey(directory);
        try (var context = TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
        context.getBean(br.com.wadahouse.repository.AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.CONVENTIONAL);
            // This UI test exercises the management screen, not the 10 s automatic capture cycle.
            context.getBean(BiometricAttendanceMonitor.class).stop();
            var student = new Student(null, "Aluno fictício da biometria", "", "", null, Belt.BLUE, null, true);
            var reader = mock(BiometricReader.class);
            when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture("TEST-ONLY-TEMPLATE-"+i.getArgument(0)));
            when(reader.templateCompatibility()).thenReturn(CompletableFuture.completedFuture("test-format"));
            Set<Long> ids = ConcurrentHashMap.newKeySet(); ids.add(900001L);
            when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
            when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("Leitor simulado para teste", "1.6.4", "UI-TEST-DEVICE")));
            when(reader.templateIds()).thenAnswer(i -> CompletableFuture.completedFuture(Set.copyOf(ids)));
            when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.of(900001)));
            when(reader.cancelCapture()).thenReturn(CompletableFuture.completedFuture(null));
            when(reader.deleteTemplate(anyLong())).thenAnswer(i -> {
                ids.remove(i.getArgument(0)); return CompletableFuture.completedFuture(null);
            });
            context.getBeanFactory().registerSingleton("testUiBiometricReader", reader);
            context.getBean(BiometricNotificationService.class).add("Teste da caixa","Ocorrência de teste com detalhes completos");
            long seedId=context.getBean(BiometricNotificationService.class).list().getFirst().id();
            fx(() -> {
                stage = new Stage();
                var scroll = new ScrollPane(context.getBean(StudentView.class).create()); scroll.setFitToWidth(true);
                var scene = new Scene(scroll, 1050, 800);
                scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());
                stage.setScene(scene); stage.show(); ((TitledPane)scene.lookup("#biometric-maintenance")).setExpanded(true); return null;
            });
            idle();
            fx(()->{
                var form=(VBox)stage.getScene().lookup("#studentForm");var slot=stage.getScene().lookup("#biometricManagementSlot");
                assertThat(slot.getParent()).isSameAs(form);assertThat(form.getChildren().getLast()).isSameAs(slot);
                assertThat(stage.getScene().lookup("#biometric-maintenance").getParent()).isSameAs(slot);
                assertThat(stage.getScene().lookup("#real-biometric-reconciliation")).isNull();assertThat(stage.getScene().lookup("#real-biometric-deletion-pending")).isNull();
                return null;
            });
            await(()->!table("biometric-notifications").isDisabled()&&!table("biometric-notifications").getItems().isEmpty());
            for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                fx(()->{stage.setWidth(size[0]-225);stage.setHeight(size[1]-140);return null;});Thread.sleep(200);
                fx(()->{var table=table("biometric-notifications");stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();assertThat(table.getColumns()).hasSize(4);assertThat(table.getWidth()).isLessThanOrEqualTo(stage.getScene().getWidth());assertThat(table.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar b&&b.getOrientation()==javafx.geometry.Orientation.HORIZONTAL).map(n->(ScrollBar)n)).allMatch(b->!b.isVisible());return null;});
            }
            fx(()->{var table=table("biometric-notifications");table.applyCss();table.layout();Platform.runLater(notificationAction(seedId,"Ver detalhes")::fire);return null;});
            await(()->Window.getWindows().stream().anyMatch(w->w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane p&&p.getContent() instanceof TextArea));
            fx(()->{var pane=(DialogPane)Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane p&&p.getContent() instanceof TextArea).findFirst().orElseThrow().getScene().getRoot();assertThat(((TextArea)pane.getContent()).getText()).contains("detalhes completos");((Button)pane.lookupButton(ButtonType.OK)).fire();notificationAction(seedId,"Excluir").fire();return null;});
            await(()->!table("biometric-notifications").isDisabled()&&table("biometric-notifications").getItems().stream().noneMatch(n->((br.com.wadahouse.repository.BiometricNotificationRepository.Notification)n).id()==seedId));
            context.getBean(BiometricNotificationService.class).add("Teste","Notificação para limpeza");
            fx(()->{stage.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals("Atualizar notificações")).map(n->(Button)n).findFirst().orElseThrow().fire();return null;});
            await(()->!table("biometric-notifications").isDisabled()&&table("biometric-notifications").getItems().stream().anyMatch(n->((br.com.wadahouse.repository.BiometricNotificationRepository.Notification)n).description().equals("Notificação para limpeza")));
            fx(()->{confirmAndClick("biometric-clear-notifications");return null;});
            await(()->!table("biometric-notifications").isDisabled()&&table("biometric-notifications").getItems().isEmpty());
            assertThat(ids).containsExactly(900001L);verify(reader,never()).deleteTemplate(anyLong());
            fx(() -> {
                assertThat(label("real-biometric-selected-student")).contains("Nenhum aluno selecionado");
                ((TextField) stage.getScene().lookup("#student-name")).setText(student.fullName());
                @SuppressWarnings("unchecked") var belt = (ComboBox<Belt>) stage.getScene().lookup("#student-belt");
                belt.setValue(Belt.BLUE);
                click("student-save"); return null;
            });
            idle();
            fx(() -> {
                assertThat(table("student-table").getSelectionModel().getSelectedItem()).isNotNull();
                assertThat(stage.getScene().lookup("#student-biometric-enroll")).isNull();
                assertThat(table("student-table").getColumns()).noneMatch(column -> column.getText().contains("simulada"));
                assertThat(label("real-biometric-selected-student")).contains(student.fullName(), "Ativo");
                return null;
            });
            fx(() -> { click("real-biometric-enroll"); return null; });
            feedback("não concluída", "Selecione o dedo");
            verify(reader, never()).enroll(anyLong());
            fx(() -> {
                assertThat(label("real-biometric-status")).contains("Monitor parado").doesNotContain("Conecte o leitor");
                assertThat(finger().getItems()).hasSize(10).contains("Polegar direito", "Mínimo esquerdo");
                assertThat(finger().isEditable()).isFalse();
                finger().setValue("Indicador direito");
                assertThat(table("real-biometric-device-table").getItems()).hasSize(1);
                selectDeviceId(900001L);
                confirmAndClick("real-biometric-link"); return null;
            });
            feedback("vinculada com sucesso", "Indicador direito");
            idle();
            await(() -> table("real-biometric-table").getItems().size() == 1);
            fx(() -> {
                assertThat(table("real-biometric-table").getItems()).hasSize(1);
                assertThat(label("real-biometric-status")).contains("UI-TEST-DEVICE");
                var association = ((StudentBiometricService.Listed) table("real-biometric-table").getItems().getFirst()).association();
                assertThat(association.fingerLabel()).isEqualTo("Indicador direito");
                selectDeviceId(900001L);
                assertThat(stage.getScene().lookup("#real-biometric-link").isDisabled()).isTrue();
                return null;
            });
            var diagnostic = context.getBean(BiometricDeviceManager.class).testIdentification();
            assertThat(diagnostic.status()).isEqualTo(StudentBiometricService.IdentificationStatus.IDENTIFIED);
            assertThat(diagnostic.student().fullName()).isEqualTo(student.fullName());
            fx(() -> {
                snapshot();
                table("real-biometric-table").getSelectionModel().selectFirst();
                confirmAndClick("real-biometric-unlink"); return null;
            });
            feedback("removido com sucesso", "permanece no leitor");
            idle();
            await(() -> table("real-biometric-table").getItems().isEmpty());
            var unlinked = context.getBean(BiometricDeviceManager.class).testIdentification();
            assertThat(unlinked.status()).isEqualTo(StudentBiometricService.IdentificationStatus.UNASSOCIATED);
            var entered = new CountDownLatch(1);
            var capture = new CompletableFuture<Void>();
            when(reader.enroll(anyLong())).thenAnswer(i -> { entered.countDown(); return capture; });
            when(reader.cancelCapture()).thenAnswer(i -> {
                capture.completeExceptionally(new BiometricException(BiometricException.Reason.CANCELED, "capturar", "ERROR_CAPTURE_CANCELED"));
                return CompletableFuture.completedFuture(null);
            });
            fx(() -> { confirmAndClick("real-biometric-enroll"); return null; });
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            fx(() -> {
                assertThat(stage.getScene().lookup("#student-table").isDisabled()).isTrue();
                assertThat(stage.getScene().lookup("#real-biometric-cancel").isDisabled()).isFalse();
                click("real-biometric-cancel"); return null;
            });
            feedback("não concluída", "cancelada");
            idle();
            fx(() -> { assertThat(label("real-biometric-message")).contains("ERROR_CAPTURE_CANCELED"); return null; });
            fx(() -> { click("real-biometric-refresh"); return null; });
            idle();
            fx(() -> {
                assertThat(stage.getScene().lookup("#real-biometric-reconciliation")).isNull();
                assertThat(table("biometric-notifications").getItems()).anyMatch(n->((br.com.wadahouse.repository.BiometricNotificationRepository.Notification)n).details().contains("cancelada"));
                // Saving an existing student must preserve its selection as well.
                click("student-save"); return null;
            });
            idle();
            Long savedId = fx(() -> {
                assertThat(label("real-biometric-selected-student")).contains(student.fullName());
                assertThat(stage.getScene().lookup("#real-biometric-enroll").isDisabled()).isFalse();
                finger().setValue("Polegar esquerdo");
                return ((Student) table("student-table").getSelectionModel().getSelectedItem()).id();
            });
            // Complete a new enrollment through the same UI action used with the real reader.
            when(reader.enroll(anyLong())).thenReturn(CompletableFuture.failedFuture(
                    new BiometricException(BiometricException.Reason.CAPTURE, "cadastrar", "ERROR_MERGING")));
            fx(() -> {
                assertThat(label("real-biometric-capture-guide")).contains("mesmo dedo","validação final independente");
                confirmAndClick("real-biometric-enroll"); return null;
            });
            feedback("não concluída", "combinar as três amostras");
            idle();
            fx(() -> {
                assertThat(label("real-biometric-message")).contains("combinar", "MESMO DEDO", "ERROR_MERGING");
                assertThat(table("real-biometric-table").getItems()).isEmpty();
                assertThat(stage.getScene().lookup("#real-biometric-enroll").isDisabled()).isFalse();
                click("real-biometric-refresh"); return null;
            });
            idle();
            fx(() -> {
                assertThat(table("biometric-notifications").getItems()).anyMatch(n->((br.com.wadahouse.repository.BiometricNotificationRepository.Notification)n).details().contains("combinar"));
                return null;
            });
            var enrolledId = new AtomicReference<Long>();
            when(reader.enroll(anyLong())).thenAnswer(i -> {
                long id = i.getArgument(0);
                ids.add(id); enrolledId.set(id);
                return CompletableFuture.completedFuture(null);
            });
            fx(() -> {
                assertThat(stage.getScene().lookup("#real-biometric-enroll").isDisabled()).isFalse();
                confirmAndClick("real-biometric-enroll"); return null;
            });
            feedback("cadastrada com sucesso", "Polegar esquerdo");
            idle();
            await(() -> table("real-biometric-table").getItems().size() == 1);
            fx(() -> {
                assertThat(label("real-biometric-message")).contains("Digital cadastrada e associada");
                var row = (StudentBiometricService.Listed) table("real-biometric-table").getItems().getFirst();
                assertThat(row.association().studentId()).isEqualTo(savedId);
                assertThat(row.association().templateId()).isEqualTo(enrolledId.get());
                assertThat(row.association().fingerLabel()).isEqualTo("Polegar esquerdo");
                return null;
            });
            verify(reader).enroll(enrolledId.get());
            fx(() -> {
                selectDeviceId(enrolledId.get());
                answerAndClick("real-biometric-delete", ButtonType.CANCEL); return null;
            });
            verify(reader, never()).deleteTemplate(anyLong());
            fx(() -> { confirmAndClick("real-biometric-delete"); return null; });
            feedback("excluída com sucesso", Long.toString(enrolledId.get()));
            idle();
            await(() -> table("real-biometric-table").getItems().isEmpty());
            fx(() -> {
                assertThat(table("real-biometric-device-table").getItems()).hasSize(1);
                selectDeviceId(900001L);
                confirmAndClick("real-biometric-delete"); return null;
            });
            feedback("excluída com sucesso", "900001");
            idle();
            fx(() -> { assertThat(table("real-biometric-device-table").getItems()).isEmpty(); return null; });
            // Managed enrollment uses actual progress and explicit operator steps, without hardware.
            context.getBean(br.com.wadahouse.repository.AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.MANAGED);
            var nativeContent=new java.util.concurrent.ConcurrentHashMap<Long,String>();
            var captured=new java.util.concurrent.atomic.AtomicInteger();var rejectedB=new java.util.concurrent.atomic.AtomicBoolean();
            when(reader.supportsManagedEnrollment()).thenReturn(true);
            when(reader.sensorFree()).thenReturn(CompletableFuture.completedFuture(true));
            when(reader.captureSample()).thenAnswer(i->CompletableFuture.completedFuture(new BiometricReader.Sample(List.of("QQ==","Qg==","Qg==","Qw==","RA==").get(captured.getAndIncrement()),80)));
            when(reader.matches(anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(!("Qg==".equals(i.getArgument(1))&&rejectedB.compareAndSet(false,true))));
            when(reader.merge(anyString(),anyString(),anyString())).thenReturn(CompletableFuture.completedFuture("TQ=="));
            when(reader.saveNewTemplate(anyLong(),anyString())).thenAnswer(i->{long id=i.getArgument(0);ids.add(id);nativeContent.put(id,i.getArgument(1));return CompletableFuture.completedFuture(null);});
            when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture(nativeContent.get(i.getArgument(0))));
            when(reader.matchesById(anyLong(),anyString())).thenReturn(CompletableFuture.completedFuture(true));
            fx(()->{confirmAndClick("real-biometric-enroll");return null;});
            await(()->!stage.getScene().lookup("#real-biometric-enrollment-continue").isDisabled());
            for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                fx(()->{stage.setWidth(size[0]-225);stage.setHeight(size[1]-140);return null;});
                await(()->stage.getScene().getWidth()<=size[0]-225 && stage.getScene().getWidth()>size[0]-260);
                fx(()->{
                    stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                    var panel=stage.getScene().lookup("#real-biometric-enrollment-progress");
                    assertThat(panel.isVisible()).isTrue();assertThat(panel.getBoundsInLocal().getWidth()).isLessThanOrEqualTo(stage.getScene().getWidth());
                    var button=stage.getScene().lookup("#real-biometric-enrollment-continue");button.requestFocus();assertThat(button.isFocused()).isTrue();
                    snapshot(panel,"managed-enrollment-"+size[0]+"x"+size[1]+".png");
                    return null;
                });
            }
            for(int accepted:List.of(1,1,2,3)){
                int before=captured.get();fx(()->{click("real-biometric-enrollment-continue");return null;});
                await(()->captured.get()>before&&!stage.getScene().lookup("#real-biometric-enrollment-continue").isDisabled());
                fx(()->{assertThat(((ProgressBar)stage.getScene().lookup("#real-biometric-enrollment-bar")).getProgress()).isEqualTo(accepted/4.0);return null;});
            }
            fx(()->{assertThat(label("real-biometric-enrollment-step")).contains("Validação final");click("real-biometric-enrollment-continue");return null;});
            feedback("cadastrada com sucesso","Polegar esquerdo");idle();
            assertThat(captured.get()).isEqualTo(5);
            fx(()->{var row=(StudentBiometricService.Listed)table("real-biometric-table").getItems().getFirst();selectDeviceId(row.association().templateId());confirmAndClick("real-biometric-delete");return null;});
            feedback("excluída com sucesso","");idle();
            context.getBean(StudentService.class).deactivate(savedId);
            fx(() -> { click("student-search-submit"); return null; });
            idle();
            fx(() -> {
                assertThat(label("real-biometric-selected-student")).contains("Inativo", "ative e salve");
                assertThat(stage.getScene().lookup("#real-biometric-link").isDisabled()).isTrue();
                click("student-new");
                assertThat(finger().getValue()).isNull();
                assertThat(label("real-biometric-selected-student")).contains("Nenhum aluno selecionado");
                return null;
            });
            assertThat(context.getBean(org.springframework.jdbc.core.JdbcTemplate.class)
                    .queryForObject("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='access_attempt'", Integer.class)).isZero();
            assertThat(ids).isEmpty();
        } finally {
            fx(() -> { if (stage != null) stage.close(); return null; });
            Platform.exit();
        }
    }

    private void snapshot() throws Exception {
        snapshot(stage.getScene().lookup("#real-biometric-panel"), "phase3-biometric-ui.png");
    }

    private void snapshot(javafx.scene.Node panel, String filename) throws Exception {
        var image = panel.snapshot(null, null);
        int width = (int) image.getWidth(), height = (int) image.getHeight();
        var buffered = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) buffered.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        javax.imageio.ImageIO.write(buffered, "png", Path.of("target", filename).toFile());
    }

    private Button notificationAction(long id,String text){
        return table("biometric-notifications").lookupAll(".button").stream().filter(n->{
            if(!(n instanceof Button b)||!b.getText().equals(text))return false;
            for(var parent=n.getParent();parent!=null;parent=parent.getParent())if(parent instanceof TableRow<?> row)return row.getItem() instanceof br.com.wadahouse.repository.BiometricNotificationRepository.Notification item && item.id()==id;
            return false;
        }).map(n->(Button)n).findFirst().orElseThrow();
    }
    private TableView<?> table(String id) { return (TableView<?>) stage.getScene().lookup("#" + id); }
    private void selectDeviceId(long id) {
        var table = table("real-biometric-device-table");
        for (int index = 0; index < table.getItems().size(); index++)
            if (((StudentBiometricService.DeviceTemplate) table.getItems().get(index)).templateId() == id) {
                table.getSelectionModel().select(index); return;
            }
        throw new AssertionError("ID não encontrado no inventário: " + id);
    }
    @SuppressWarnings("unchecked")
    private ComboBox<String> finger() { return (ComboBox<String>) stage.getScene().lookup("#real-biometric-finger"); }

    private void feedback(String title, String text) throws Exception {
        await(() -> Window.getWindows().stream().anyMatch(w -> w.isShowing()
                && w.getScene().getRoot() instanceof DialogPane pane && "real-biometric-feedback".equals(pane.getId())));
        fx(() -> {
            Window window = Window.getWindows().stream().filter(w -> w.isShowing()
                    && w.getScene().getRoot() instanceof DialogPane pane && "real-biometric-feedback".equals(pane.getId()))
                    .findFirst().orElseThrow();
            var pane = (DialogPane) window.getScene().getRoot();
            assertThat(((Stage) window).getOwner()).isEqualTo(stage);
            assertThat(((Stage) window).getModality()).isEqualTo(Modality.WINDOW_MODAL);
            assertThat(pane.getHeaderText()).contains(title);
            assertThat(pane.getContentText()).contains(text).doesNotContain("ERROR_MERGING", "operationId", "Exception");
            snapshot(pane, title.contains("não concluída") ? "biometric-feedback-error.png" : "biometric-feedback-success.png");
            ((Button) pane.lookupButton(ButtonType.OK)).fire();
            return null;
        });
    }
    private String label(String id) { return ((Label) stage.getScene().lookup("#" + id)).getText(); }
    private void click(String id) { ((Button) stage.getScene().lookup("#" + id)).fire(); }

    private void confirmAndClick(String id) {
        answerAndClick(id, ButtonType.OK);
    }

    private void answerAndClick(String id, ButtonType answer) {
        Platform.runLater(() -> {
            for (Window window : List.copyOf(Window.getWindows())) {
                if (window != stage && window.isShowing() && window.getScene().getRoot() instanceof DialogPane pane)
                    ((Button) pane.lookupButton(answer)).fire();
            }
        });
        click(id);
    }

    private void idle() throws Exception {
        await(() -> !stage.getScene().lookup("#students-root").isDisabled()
                && !stage.getScene().lookup("#student-table").isDisabled() && !table("biometric-notifications").isDisabled());
    }

    private void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!fx(condition::getAsBoolean)) {
            if (System.nanoTime() > deadline) throw new AssertionError("Operação da interface não concluiu.");
            Thread.sleep(40);
        }
    }

    private <T> T fx(Callable<T> action) throws Exception {
        var future = new FutureTask<T>(action); Platform.runLater(future); return future.get(30, TimeUnit.SECONDS);
    }
}
