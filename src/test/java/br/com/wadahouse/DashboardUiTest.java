package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.chart.AreaChart;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessResourceFailureException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named="wadahouse.dashboardUiTest",matches="true")
class DashboardUiTest {
    @TempDir Path directory;
    private Stage stage;
    @Test void realDashboardStatesPeriodsNavigationRolesAndLayouts() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(DashboardService.class);
            var empty=fx(()->{
                stage=new Stage();var page=DashboardView.create(service,p->{},()->{});show(page);return page;
            });awaitLoaded();
            fx(()->{assertThat(label("dashboard-student-value").getText()).isEqualTo("0");assertThat(find("dashboard-chart-empty").isVisible()).isTrue();assertThat(find("dashboard-agenda-empty").isVisible()).isTrue();assertThat(find("dashboard-activities-empty").isVisible()).isTrue();verifyWarningDismissal(empty.controller());empty.controller().dispose();return null;});
            var fixture=new DashboardFixture(context);
            fx(()->{context.getBean(MainWindow.class).show(stage);fill("login-username","jucie");fill("login-password",TestSupport.PASSWORD);click("login-submit");return null;});awaitLoaded();
            fx(()->{
                assertThat(label("page-title").getText()).isEqualTo("Visão geral da academia");
                assertThat(label("dashboard-institution").getText()).isEqualTo("Visão Geral da Academia - Academia dos testes do painel");assertThat(label("dashboard-greeting").getText()).contains("Juciê Lima");
                assertThat(label("dashboard-student-value").getText()).isEqualTo("12");assertThat(label("dashboard-class-value").getText()).isEqualTo("2");assertThat(label("dashboard-session-value").getText()).isEqualTo("7");
                assertThat(((ListView<?>)find("dashboard-agenda")).getItems()).hasSize(7);assertThat(find("dashboard-belts").lookupAll(".progress-bar")).hasSize(12);
                return null;
            });
            fx(()->{
                assertThat(find("breadcrumb").getAccessibleText()).isEqualTo("Operacional → Painel Geral");
                assertThat(find("dashboard-warnings").isManaged()).isFalse();
                click("dashboard-enroll");return null;
            });
            await(()->find("student-name")!=null&&!find("students-root").isDisabled());
            fx(()->{
                assertThat(find("breadcrumb").getAccessibleText()).isEqualTo("Operacional → Alunos → Matricular Aluno");
                fill("student-name","Rascunho preservado");click("nav-dashboard");
                assertThat(((ToggleButton)find("nav-students")).isSelected()).isTrue();
                assertThat(find("breadcrumb").getAccessibleText()).contains("Matricular Aluno");
                var pane=(DialogPane)Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane).findFirst().orElseThrow().getScene().getRoot();
                var stay=pane.getButtonTypes().stream().filter(t->t.getButtonData()==ButtonBar.ButtonData.CANCEL_CLOSE).findFirst().orElseThrow();
                ((Button)pane.lookupButton(stay)).fire();
                assertThat(((TextField)find("student-name")).getText()).isEqualTo("Rascunho preservado");
                click("nav-dashboard");
                pane=(DialogPane)Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane).findFirst().orElseThrow().getScene().getRoot();
                var discard=pane.getButtonTypes().stream().filter(t->t.getButtonData()==ButtonBar.ButtonData.NO).findFirst().orElseThrow();
                ((Button)pane.lookupButton(discard)).fire();return null;
            });awaitLoaded();
            for(int days:List.of(7,30,90)){
                var expected=service.load(service.sessionStamp(),days);
                fx(()->{selectPeriod(days);return null;});awaitLoaded();
                fx(()->{assertThat(label("dashboard-attendance-value").getText()).isEqualTo(expected.presences().toString());assertThat(label("dashboard-chart-summary").getText()).contains("presença(s)");assertThat(((AreaChart<?,?>)find("dashboard-chart")).getData()).isNotEmpty();return null;});
            }
            fx(()->{selectPeriod(30);return null;});awaitLoaded();
            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});
                await(()->stage.getScene().getWidth()>size[0]-40&&stage.getScene().getWidth()<=size[0]&&stage.getScene().getHeight()>size[1]-70);
                fx(()->{
                    find("dashboard-open-students").requestFocus();press(find("dashboard-open-students"),KeyCode.TAB,false);assertThat(find("dashboard-open-classes").isFocused()).isTrue();
                    press(find("dashboard-open-classes"),KeyCode.TAB,true);assertThat(find("dashboard-open-students").isFocused()).isTrue();
                    find("dashboard-refresh").requestFocus();press(find("dashboard-refresh"),KeyCode.SPACE,false);return null;
                });awaitLoaded();
                fx(()->{
                    var root=find("dashboard-root");stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                    var refresh=(Button)find("dashboard-refresh");var enroll=(Button)find("dashboard-enroll");
                    assertThat(refresh.getText()).isEmpty();assertThat(refresh.getTooltip().getText()).contains("Atualizar indicadores","Atualizado às");
                    var r=refresh.localToScene(refresh.getBoundsInLocal());var e=enroll.localToScene(enroll.getBoundsInLocal());
                    assertThat(r.getMaxX()).isLessThan(e.getMinX());assertThat(r.getHeight()).isCloseTo(e.getHeight(),within(1.0));assertThat(r.getMinY()).isCloseTo(e.getMinY(),within(1.0));
                    assertThat(find("dashboard-header").getBoundsInLocal().getHeight()).isLessThan(100);
                    assertThat(find("dashboard-period")).isNotInstanceOf(ComboBox.class);
                    var selected=((ToggleButton)find("dashboard-period-30"));assertThat(selected.isSelected()).isTrue();selected.fire();assertThat(selected.isSelected()).isTrue();
                    for(String id:List.of("dashboard-open-students","dashboard-open-classes","dashboard-open-sessions","dashboard-open-settings")){
                        assertThat(find(id).lookup(".dashboard-shortcut-icon")).isNotNull();assertThat(find(id).getBoundsInLocal().getHeight()).isLessThanOrEqualTo(80);
                    }

                    for(String selector:List.of(".dashboard-card",".dashboard-shortcut"))for(Node n:root.lookupAll(selector))if(n.isVisible()){
                        var bounds=root.sceneToLocal(n.localToScene(n.getBoundsInLocal()));assertThat(bounds.getMinX()).isGreaterThanOrEqualTo(-0.5);assertThat(bounds.getMaxX()).isLessThanOrEqualTo(root.getBoundsInLocal().getWidth()+0.5);
                    }
                    var scroll=outerScroll();scroll.setVvalue(0);stage.getScene().getRoot().layout();screenshot("dashboard-"+size[0]+"x"+size[1]+"-top");
                    var bounds=scroll.getContent().sceneToLocal(find("dashboard-chart-card").localToScene(find("dashboard-chart-card").getBoundsInLocal()));
                    double range=scroll.getContent().getBoundsInLocal().getHeight()-scroll.getViewportBounds().getHeight();
                    scroll.setVvalue(Math.max(0,Math.min(1,(bounds.getMinY()-8)/range)));stage.getScene().getRoot().layout();screenshot("dashboard-"+size[0]+"x"+size[1]+"-middle");
                    scroll.setVvalue(1);stage.getScene().getRoot().layout();screenshot("dashboard-"+size[0]+"x"+size[1]+"-bottom");
                    assertThat(scroll.getContent().getBoundsInLocal().getHeight()).isGreaterThan(scroll.getViewportBounds().getHeight());return null;
                });
            }
            for(var shortcut:Map.of("students","students-root","classes","classes-root","sessions","sessions-root","settings","academy-root").entrySet()){
                fx(()->{click("dashboard-open-"+shortcut.getKey());return null;});await(()->find(shortcut.getValue())!=null&&!find(shortcut.getValue()).isDisabled());
                fx(()->{click("nav-dashboard");return null;});awaitLoaded();
            }
            fx(()->{var agenda=(ListView<?>)find("dashboard-agenda");agenda.scrollTo(agenda.getItems().size()-1);return null;});
            fx(()->{var buttons=find("dashboard-agenda").lookupAll(".dashboard-link");assertThat(buttons).isNotEmpty();((Button)buttons.iterator().next()).fire();return null;});await(()->find("sessions-root")!=null);
            fx(()->{click("nav-dashboard");return null;});awaitLoaded();
            login("dashboard-teacher");awaitLoaded();
            fx(()->{assertThat(label("dashboard-class-value").getText()).isEqualTo("1");assertThat(((ListView<?>)find("dashboard-agenda")).getItems()).hasSize(5);assertThat(find("dashboard-open-settings").isVisible()).isFalse();return null;});
            long pupil=context.getBean(UserRepository.class).insert("dashboard-student","Aluno do painel",TestSupport.HASH,Role.STUDENT,true,fixture.ownStudent);
            fixture.jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",pupil);
            login("dashboard-student");awaitLoaded();
            fx(()->{
                assertThat(label("dashboard-student-value").getText()).isEqualTo("1");assertThat(find("dashboard-class-card").isVisible()).isFalse();assertThat(find("dashboard-class-card").isManaged()).isFalse();
                assertThat(find("dashboard-chart-card").isVisible()).isFalse();assertThat(find("dashboard-agenda-card").isManaged()).isFalse();
                assertThat(find("dashboard-activity-card").isManaged()).isFalse();assertThat(label("dashboard-greeting").getText()).contains("acesso pessoal");screenshot("dashboard-student");return null;
            });

            TestSupport.loginDeveloper(context);var repository=spy(new DashboardRepository(fixture.jdbc));var controlled=fixture.service(repository);
            doThrow(new DataAccessResourceFailureException("SEGREDO_SQL_SINTETICO")).when(repository).agenda(any(),any());
            var failed=fx(()->{var page=DashboardView.create(controlled,p->{},()->{});show(page);return page;});
            await(()->find("dashboard-error").isVisible());closeFeedback();
            fx(()->{assertThat(find("dashboard-data").isVisible()).isFalse();assertThat(label("dashboard-student-value").getText()).isEqualTo("—");assertThat(label("dashboard-error-text").getText()).doesNotContain("SEGREDO_SQL");assertThat(label("dashboard-institution").getText()).isEqualTo("Dashboard indisponível");screenshot("dashboard-error");return null;});
            doCallRealMethod().when(repository).agenda(any(),any());
            fx(()->{click("dashboard-refresh");return null;});awaitLoaded();
            fx(()->{assertThat(find("dashboard-error").isVisible()).isFalse();failed.controller().dispose();return null;});

            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            doAnswer(invocation->{entered.countDown();if(!release.await(20,TimeUnit.SECONDS))throw new AssertionError("Sem liberação");return invocation.callRealMethod();}).when(repository).students(anyBoolean(),any());
            var stale=fx(()->{var page=DashboardView.create(controlled,p->{},()->{});show(page);return page;});
            assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();
            fx(()->{assertThat(find("dashboard-refresh").isDisabled()).isTrue();assertThat(find("refreshProgress").isVisible()).isTrue();click("dashboard-refresh");return null;});
            context.getBean(AuthenticationService.class).logout();release.countDown();
            await(()->find("dashboard-error").isVisible());
            fx(()->{assertThat(label("dashboard-error-text").getText()).contains("sessão");assertThat(find("dashboard-data").isVisible()).isFalse();assertThat(find("dashboard-refresh").isDisabled()).isTrue();stale.controller().dispose();return null;});
            TestSupport.loginDeveloper(context);doCallRealMethod().when(repository).students(anyBoolean(),any());
            var entered2=new CountDownLatch(1);var release2=new CountDownLatch(1);var finished=new CountDownLatch(1);
            doAnswer(invocation->{entered2.countDown();try{if(!release2.await(20,TimeUnit.SECONDS))throw new AssertionError("Sem liberação");return invocation.callRealMethod();}finally{finished.countDown();}}).when(repository).students(anyBoolean(),any());
            var disposed=fx(()->{var page=DashboardView.create(controlled,p->{},()->{});show(page);return page;});assertThat(entered2.await(10,TimeUnit.SECONDS)).isTrue();
            fx(()->{disposed.controller().dispose();stage.setScene(new Scene(new Label("Tela seguinte"),900,650));return null;});release2.countDown();assertThat(finished.await(10,TimeUnit.SECONDS)).isTrue();
            fx(()->{assertThat(((Label)stage.getScene().getRoot()).getText()).isEqualTo("Tela seguinte");assertThat(disposed.root().lookup("#dashboard-data").isVisible()).isFalse();stage.hide();return null;});
        }finally{fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();}
    }
    private void show(DashboardView.Page page){
        var scroll=new ScrollPane(page.root());scroll.setFitToWidth(true);var scene=new Scene(scroll,1180,760);scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());scroll.getStyleClass().add("app-root");stage.setOnHidden(null);stage.setScene(scene);stage.show();
    }
    private void login(String name)throws Exception{fx(()->{click("logout");fill("login-username",name);fill("login-password",TestSupport.PASSWORD);click("login-submit");return null;});}
    private Node find(String id){return stage.getScene().lookup("#"+id);}
    private Label label(String id){return (Label)find(id);}
    private void fill(String id,String value){((TextInputControl)find(id)).setText(value);}
    private void click(String id){((ButtonBase)find(id)).fire();}
    private void press(Node node,KeyCode code,boolean shift){node.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,shift,false,false,false));node.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED,"","",code,shift,false,false,false));}
    private void selectPeriod(int days){((ToggleButton)find("dashboard-period-"+days)).fire();}
    private void verifyWarningDismissal(br.com.wadahouse.controller.DashboardController controller){
        var first=new br.com.wadahouse.repository.AttendanceAutomationRepository.Notice("review:1",1L,"Aula aguardando conferência");
        var data=new OperationalDashboardService.Data("Parado",List.of(first),List.of(),true);
        controller.updateOperations(data);assertThat(find("dashboard-warnings").isManaged()).isTrue();
        click("dashboard-dismiss-warning");assertThat(find("dashboard-warnings").isVisible()).isFalse();assertThat(find("dashboard-warnings").isManaged()).isFalse();
        controller.updateOperations(data);assertThat(find("dashboard-warnings").isVisible()).isFalse();
        var next=new br.com.wadahouse.repository.AttendanceAutomationRepository.Notice("review:2",2L,"Outra aula aguardando conferência");
        controller.updateOperations(new OperationalDashboardService.Data("Parado",List.of(first,next),List.of(),true));assertThat(find("dashboard-warnings").isVisible()).isTrue();
        controller.updateOperations(new OperationalDashboardService.Data("Parado",List.of(),List.of(),true));assertThat(find("dashboard-warnings").isManaged()).isFalse();
    }
    private ScrollPane outerScroll(){for(Node n=find("dashboard-root").getParent();n!=null;n=n.getParent())if(n instanceof ScrollPane scroll)return scroll;throw new AssertionError("Sem rolagem");}
    private void awaitLoaded()throws Exception{await(()->find("dashboard-data")!=null&&find("dashboard-data").isVisible()&&!find("dashboard-refresh").isDisabled());}
    private void closeFeedback()throws Exception{fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane pane&&"user-feedback".equals(pane.getId()))((Button)pane.lookupButton(ButtonType.OK)).fire();return null;});}
    private void await(BooleanSupplier condition)throws Exception{long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>deadline)throw new AssertionError("Tempo excedido no Dashboard");Thread.sleep(50);}}
    private <T>T fx(Callable<T> work)throws Exception{var task=new FutureTask<>(work);Platform.runLater(task);return task.get(30,TimeUnit.SECONDS);}
    private void screenshot(String name)throws Exception{
        var image=stage.getScene().getRoot().snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);var reader=image.getPixelReader();
        for(int y=0;y<bitmap.getHeight();y++)for(int x=0;x<bitmap.getWidth();x++)bitmap.setRGB(x,y,reader.getArgb(x,y));
        Path path=Path.of("target","dashboard",name+".png");Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(bitmap,"png",path.toFile());
    }
}
