package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import br.com.wadahouse.view.MainWindow;
import br.com.wadahouse.view.NavigationPage;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "wadahouse.uiTest", matches = "true")
class NavigationUiTest {
    @TempDir Path directory;
    private Stage stage;

    @Test
    void loginMandatoryChangeNavigationAndLogout() throws Exception {
        CompletableFuture<Void> ready = new CompletableFuture<>();
        Platform.startup(() -> { Platform.setImplicitExit(false); ready.complete(null); });
        ready.get(20, TimeUnit.SECONDS);
        try (var context = TestSupport.start(directory)) {
            context.getBean(org.springframework.jdbc.core.JdbcTemplate.class).update(
                    "INSERT INTO account_photo(user_id,image,revision) SELECT id,?,1 FROM app_user WHERE username='jucie'",new byte[]{1,2,3});
            fx(() -> {
                stage = new Stage();
                context.getBean(MainWindow.class).show(stage);
                assertThat(stage.isShowing()).isTrue();
                assertThat(stage.getScene().lookup("#nav-dashboard")).isNull();
                fill("login-username", "jucie"); fill("login-password", "errada"); click("login-submit");
                return null;
            });
            await(() -> !((Button) stage.getScene().lookup("#login-submit")).isDisabled());
            closeFeedback();
            fx(() -> {
                assertThat(((Label) stage.getScene().lookup("#login-message")).getText()).contains("inválidos");
                fill("login-password", TestSupport.PASSWORD); click("login-submit"); return null;
            });
            await(() -> stage.getScene().lookup("#current-password") != null);
            fx(() -> {
                assertThat(stage.getScene().lookup("#appbar-profile-fallback").isVisible()).isTrue();
                assertThat(stage.getScene().lookup("#appbar-profile-photo").isVisible()).isFalse();
                assertThat(stage.getScene().lookup("#nav-dashboard").isDisabled()).isTrue();
                fill("current-password", TestSupport.PASSWORD);
                fill("new-password", "Nova frase de teste 42!");
                fill("confirm-password", "Nova frase de teste 42!");
                click("password-submit"); return null;
            });
            await(() -> !stage.getScene().lookup("#nav-dashboard").isDisabled());
            await(()->((Label)stage.getScene().lookup("#status-database")).getText().contains("Sistema disponível"));
            fx(()->{assertThat(((Label)stage.getScene().lookup("#status-version")).getText()).isEqualTo("WadaHouse");return null;});
            verifySessionLayouts();
            verifyTerminalMenuAccess();
            fx(() -> {
                for (NavigationPage page : NavigationPage.values()) {
                    ToggleButton button = (ToggleButton) stage.getScene().lookup(
                            "#nav-" + page.name().toLowerCase(java.util.Locale.ROOT));
                    button.fire();
                    assertThat(button.isSelected()).isTrue();
                    assertThat(button.getGraphic()).isNotNull();
                    assertThat(((Label) stage.getScene().lookup("#page-title")).getText()).isEqualTo(page.title());
                }
                assertThat(stage.getScene().lookup("#breadcrumb").getAccessibleText()).isEqualTo("Operacional → Aulas e Frequência → Calendário de aulas");
                ((ToggleButton)stage.getScene().lookup("#nav-classes")).fire();
                ((TabPane)stage.getScene().lookup("#class-tabs")).getSelectionModel().select(2);
                assertThat(stage.getScene().lookup("#breadcrumb").getAccessibleText()).isEqualTo("Operacional → Turmas e Horários → Gerenciar Horários");
                click("nav-users");
                assertThat(stage.getScene().lookup("#breadcrumb").getAccessibleText()).isEqualTo("Sistema → Usuários");
                assertThat(stage.getScene().lookup("#user-table")).isNotNull();
                assertThat(((ComboBox<?>) stage.getScene().lookup("#user-role")).getItems().contains(br.com.wadahouse.model.Role.DEVELOPER)).isFalse();
                assertThat(((ComboBox<?>) stage.getScene().lookup("#user-role")).getItems().stream().map(String::valueOf).toList())
                        .containsExactly("Administrador", "Professor", "Aluno");
                @SuppressWarnings("unchecked") var roleColumn=(TableColumn<br.com.wadahouse.model.User,String>)
                        ((TableView<?>)stage.getScene().lookup("#user-table")).getColumns().get(2);
                assertThat(roleColumn.getCellObservableValue(context.getBean(br.com.wadahouse.service.AuthorizationService.class).currentUser()).getValue())
                        .isEqualTo("Desenvolvedor");
                ((ToggleButton) stage.getScene().lookup("#nav-students")).fire();
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                click("student-save");
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            closeFeedback();
            fx(() -> {
                assertThat(((Label) stage.getScene().lookup("#student-message")).getText()).contains("obrigatório");
                fill("student-name", "Aluno da interface");
                fill("student-email", "interface@example.com");
                click("student-save");
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(table().getItems()).hasSize(1);
                table().getSelectionModel().selectFirst();
                assertThat(((TextField) stage.getScene().lookup("#student-name")).getText()).isEqualTo("Aluno da interface");
                fill("student-name", "Aluno editado");
                click("student-save");
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(table().getItems().getFirst().fullName()).isEqualTo("Aluno editado");
                assertThat(stage.getScene().lookup("#student-biometric-enroll")).isNull();
                assertThat(table().getColumns()).noneMatch(column -> column.getText().contains("simulada"));
                assertThat(stage.getScene().lookup("#nav-access")).isNull();
                assertThat(stage.getScene().lookup("#nav-history")).isNull();
                table().getSelectionModel().selectFirst();
                click("student-deactivate"); return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(table().getItems().getFirst().active()).isFalse();
                fill("student-search", "sem resultado"); click("student-search-submit");
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(table().getItems()).isEmpty();
                fill("student-search", ""); click("student-search-submit");
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(table().getItems()).hasSize(1);
                assertThat(stage.getScene().lookup("#student-demo")).isNull(); return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(table().getItems()).hasSize(1);
                click("nav-account");
                return null;
            });
            await(()->!stage.getScene().lookup("#account-tabs").isDisabled());
            fx(()->{
                assertThat(((TabPane)stage.getScene().lookup("#account-tabs")).getSelectionModel().getSelectedItem().getText()).isEqualTo("Dados pessoais");
                click("appbar-profile");
                var menu=javafx.stage.Window.getWindows().stream().filter(w->w instanceof ContextMenu m&&m.isShowing()&&"profile-menu".equals(m.getId())).map(w->(ContextMenu)w).findFirst().orElseThrow();
                menu.getItems().get(1).getStyleableNode().fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_RELEASED,0,0,0,0,javafx.scene.input.MouseButton.PRIMARY,1,false,false,false,false,false,false,false,false,false,true,null));
                assertThat(menu.isShowing()).isFalse();
                assertThat(stage.getScene().lookup("#login-username")).isNotNull();
                assertThat(stage.getScene().lookup("#nav-dashboard")).isNull();
                context.getBean(org.springframework.jdbc.core.JdbcTemplate.class)
                        .update("UPDATE app_user SET role = 'STUDENT' WHERE username = 'jucie'");
                fill("login-username", "jucie"); fill("login-password", "Nova frase de teste 42!"); click("login-submit");
                return null;
            });
            await(() -> stage.getScene().lookup("#nav-dashboard") != null);
            fx(() -> {
                assertThat(stage.getScene().lookup("#nav-students").isDisabled()).isFalse();
                assertThat(stage.getScene().lookup("#nav-plans").isDisabled()).isTrue();
                assertThat(stage.getScene().lookup("#nav-terminal").isVisible()).isFalse();
                click("nav-account");
                return null;
            });
            await(()->!stage.getScene().lookup("#account-tabs").isDisabled());
            fx(()->{
                ((TabPane)stage.getScene().lookup("#account-tabs")).getSelectionModel().select(1);
                return null;
            });
            fx(()->{
                fill("current-password", "Nova frase de teste 42!");
                fill("new-password", "Outra senha do tatame 91!");
                fill("confirm-password", "Outra senha do tatame 91!");
                click("password-submit");
                return null;
            });
            await(() -> ((Label)stage.getScene().lookup("#password-message")).getText().contains("sucesso"));
            fx(() -> {
                // Trocar a senha não pode liberar operações negadas pelo papel.
                assertThat(stage.getScene().lookup("#nav-students").isDisabled()).isFalse();
                click("logout");
                context.getBean(org.springframework.jdbc.core.JdbcTemplate.class)
                        .update("UPDATE app_user SET role = 'TEACHER' WHERE username = 'jucie'");
                fill("login-username", "jucie"); fill("login-password", "Outra senha do tatame 91!"); click("login-submit");
                return null;
            });
            await(() -> stage.getScene().lookup("#nav-dashboard") != null);
            fx(() -> {
                ((ToggleButton) stage.getScene().lookup("#nav-students")).fire();
                return null;
            });
            await(() -> !stage.getScene().lookup("#students-root").isDisabled());
            fx(() -> {
                assertThat(stage.getScene().lookup("#studentForm").isVisible()).isFalse();
                assertThat(stage.getScene().lookup("#student-demo")).isNull();
                assertThat(table().getItems()).hasSize(1);
                assertThat(((TabPane)stage.getScene().lookup("#student-tabs")).getTabs()).allMatch(t->t.getText().equals("Dados do aluno"));
                assertThat(stage.getScene().lookup("#nav-terminal").isVisible()).isFalse();
                table().getSelectionModel().selectFirst();
                // A seção incluída não deve consultar biometria para perfis sem permissão.
                assertThat(stage.getScene().lookup("#real-biometric-panel")).isNull();
                assertThat(stage.getScene().lookup("#biometric-notifications")).isNull();
                click("logout");
                return null;
            });
        } finally {
            fx(() -> { if (stage != null) stage.close(); return null; });
            Platform.exit();
        }
    }

    private void fill(String id, String value) {
        ((TextInputControl) stage.getScene().lookup("#" + id)).setText(value);
    }

    private void verifySessionLayouts() throws Exception {
        fx(() -> {((ToggleButton)stage.getScene().lookup("#nav-sessions")).fire();return null;});
        await(() -> stage.getScene().lookup("#sessions-root")!=null && !stage.getScene().lookup("#sessions-root").isDisabled());
        for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
            fx(() -> {stage.setWidth(size[0]);stage.setHeight(size[1]);sessionScroll().setVvalue(0);return null;});Thread.sleep(200);
            fx(() -> {
                stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                var scroll=sessionScroll();
                assertThat(stage.getScene().lookup("#sessions-root").getBoundsInLocal().getWidth()).isLessThanOrEqualTo(scroll.getViewportBounds().getWidth()+1);
                assertThat(stage.getScene().lookup("#lesson-biometric-monitor").isDisabled()).isFalse();
                sessionScreenshot("calendar-"+size[0]+"x"+size[1]+"-top");scroll.setVvalue(1);return null;
            });Thread.sleep(200);
            fx(() -> {
                var scroll=sessionScroll();var viewport=scroll.lookup(".viewport");
                var root=stage.getScene().lookup("#sessions-root");
                assertThat(root.localToScene(root.getBoundsInLocal()).getMaxY()).isLessThanOrEqualTo(viewport.localToScene(viewport.getBoundsInLocal()).getMaxY()+1);
                sessionScreenshot("calendar-"+size[0]+"x"+size[1]+"-bottom");return null;
            });
        }
        fx(() -> {stage.setWidth(1180);stage.setHeight(760);sessionScroll().setVvalue(0);return null;});
    }
    private ScrollPane sessionScroll(){
        for(var node=stage.getScene().lookup("#sessions-root").getParent();node!=null;node=node.getParent())if(node instanceof ScrollPane scroll)return scroll;
        throw new AssertionError("Calendário sem área de rolagem.");
    }
    private void sessionScreenshot(String name) throws Exception {
        var image=stage.getScene().getRoot().snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);var pixels=image.getPixelReader();
        for(int y=0;y<bitmap.getHeight();y++)for(int x=0;x<bitmap.getWidth();x++)bitmap.setRGB(x,y,pixels.getArgb(x,y));
        Path path=Path.of("target","phase43",name+".png");java.nio.file.Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(bitmap,"png",path.toFile());
    }

    private void verifyTerminalMenuAccess() throws Exception {
        fx(() -> {
            var entry = (Button) stage.getScene().lookup("#nav-terminal");
            assertThat(entry).isNotNull();
            assertThat(entry.isVisible()).isTrue();
            assertThat(entry.getText()).isEqualTo("Monitor biométrico");
            assertThat(entry.getGraphic()).isNotNull();
            entry.fire();
            return null;
        });
        await(() -> terminalWindow() != null);
        fx(() -> {
            var first = terminalWindow();
            assertThat(first.isShowing()).isTrue();
            assertThat(first.isIconified()).isFalse();
            first.setIconified(true);
            ((Button) stage.getScene().lookup("#nav-terminal")).fire();
            var reopened = terminalWindow();
            assertThat(reopened).isSameAs(first);
            assertThat(reopened.isShowing()).isTrue();
            assertThat(terminalWindows()).hasSize(1);
            // O menu abre a janela sem trocar a página em exibição.
            assertThat(((Label) stage.getScene().lookup("#page-title")).getText())
                    .isEqualTo(NavigationPage.SESSIONS.title());
            return null;
        });
        await(() -> !terminalWindow().isIconified());
    }

    private Stage terminalWindow() {
        return terminalWindows().stream().findFirst().orElse(null);
    }

    private java.util.List<Stage> terminalWindows() {
        return javafx.stage.Window.getWindows().stream()
                .filter(window -> window instanceof Stage candidate && candidate.getTitle() != null
                        && candidate.getTitle().contains("Terminal do aluno"))
                .map(window -> (Stage) window).toList();
    }

    @SuppressWarnings("unchecked")
    private TableView<br.com.wadahouse.model.Student> table() {
        return (TableView<br.com.wadahouse.model.Student>) stage.getScene().lookup("#student-table");
    }

    private void click(String id) {
        ((Button) stage.getScene().lookup("#" + id)).fire();
    }

    private void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!fx(condition::getAsBoolean)) {
            if (System.nanoTime() > deadline) throw new AssertionError("Tempo excedido na operação gráfica");
            Thread.sleep(50);
        }
    }

    private void closeFeedback() throws Exception {
        fx(() -> {for(var w:java.util.List.copyOf(javafx.stage.Window.getWindows()))
            if(w!=stage && w.isShowing() && w.getScene().getRoot() instanceof DialogPane pane && "user-feedback".equals(pane.getId()))
                ((Button)pane.lookupButton(ButtonType.OK)).fire();return null;});
    }

    private <T> T fx(Callable<T> operation) throws Exception {
        FutureTask<T> task = new FutureTask<>(operation);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }
}
