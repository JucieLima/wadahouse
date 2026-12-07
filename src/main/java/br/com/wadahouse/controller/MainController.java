package br.com.wadahouse.controller;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.AuthenticationService;
import br.com.wadahouse.service.AuthorizationService;
import br.com.wadahouse.service.AccountProfileService;
import br.com.wadahouse.service.AcademySettingsService;
import br.com.wadahouse.service.DashboardService;
import br.com.wadahouse.view.*;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public class MainController {
    @FXML private VBox navigation;
    @FXML private Label pageTitle, pageSubtitle, userName, userRole;
    @FXML private Button profileButton;
    @FXML private ContextMenu profileMenu;
    @FXML private javafx.scene.image.ImageView profilePhoto;
    @FXML private org.kordamp.ikonli.javafx.FontIcon profileFallback;
    private long photoRequest;
    @FXML private Label databaseStatus,readerStatus,monitorStatus,versionStatus;
    @FXML private ScrollPane pageScroll;
    @FXML private BreadcrumbController breadcrumbsController;
    private NavigationPage currentPage;
    private String contextTitle,calendarContext;
    private Runnable contextParent,calendarParent;
    private javafx.animation.Timeline statusUpdates;
    private boolean statusBusy,closed;
    @org.springframework.beans.factory.annotation.Autowired private br.com.wadahouse.service.ApplicationStatusService statusService;
    @org.springframework.beans.factory.annotation.Autowired private br.com.wadahouse.service.BiometricKeyService biometricKeys;
    @FXML private StackPane content;
    @FXML private ToggleGroup group;
    @FXML private ToggleButton dashboard, students, plans, classes, sessions;
    @FXML private Button users,account,settings,terminalButton;
    private final AuthenticationService auth;
    private final StudentView studentView;
    private final AuthorizationService authorization;
    private final UserManagementView userManagement;
    private final TrainingClassView trainingClassView;
    private final TrainingSessionView trainingSessionView;
    private Runnable logoutAction;
    private final br.com.wadahouse.service.OperationalDashboardService operations;
    private final StudentTerminalWindow terminal;
    private final AccountProfileService profiles;
    private AccountController accountController;
    private StudentController studentController;
    private final AcademySettingsService academySettings;
    private AcademySettingsController settingsController;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<MaintenanceController> maintenanceControllers;
    private final DashboardService dashboardService;
    private DashboardController dashboardController;
    private OperationalDashboardController operationsController;
    private final br.com.wadahouse.service.BiometricAttendanceMonitor biometricMonitor;
    private final br.com.wadahouse.service.BiometricDeviceManager biometricDeviceManager;
    private final br.com.wadahouse.service.ClassAttendanceService attendanceService;
    private final br.com.wadahouse.service.SessionService identity;
    private BiometricMonitorController monitorController;
    private javafx.scene.Node monitorCalendar;

    public MainController(AuthenticationService auth, StudentView studentView,
            AuthorizationService authorization, UserManagementView userManagement,
            TrainingClassView trainingClassView, TrainingSessionView trainingSessionView,AccountProfileService profiles,
            AcademySettingsService academySettings,DashboardService dashboardService,
            br.com.wadahouse.service.BiometricAttendanceMonitor biometricMonitor,
            br.com.wadahouse.service.ClassAttendanceService attendanceService,br.com.wadahouse.service.SessionService identity,br.com.wadahouse.service.OperationalDashboardService operations,StudentTerminalWindow terminal,
            br.com.wadahouse.service.BiometricDeviceManager biometricDeviceManager) {
        this.operations=operations;this.terminal=terminal;this.biometricDeviceManager=biometricDeviceManager;
        this.biometricMonitor=biometricMonitor;this.attendanceService=attendanceService;this.identity=identity;
        this.dashboardService=dashboardService;
        this.academySettings=academySettings;
        this.profiles=profiles;
        this.trainingSessionView=trainingSessionView;
        this.auth = auth;
        this.studentView = studentView;
        this.authorization = authorization;
        this.userManagement = userManagement;
        this.trainingClassView = trainingClassView;
    }

    public void setLogoutAction(Runnable action) { logoutAction = action; }

    @FXML private void initialize() {
        var user = auth.requireUser();
        setUser(user);
        content.addEventHandler(PageContextEvent.CHANGED,event->{
            showPageContext(event.title(),event.parent());
            if("Matricular Aluno".equals(event.title())||"Editar Aluno".equals(event.title()))javafx.application.Platform.runLater(()->{
                var form=content.lookup("#studentForm");if(form==null||currentPage!=NavigationPage.STUDENTS)return;
                content.applyCss();content.layout();
                double y=content.sceneToLocal(form.localToScene(form.getBoundsInLocal())).getMinY();
                double range=content.getBoundsInLocal().getHeight()-pageScroll.getViewportBounds().getHeight();
                pageScroll.setVvalue(range>0?Math.max(0,Math.min(1,y/range)):0);
            });
            event.consume();
        });
        statusUpdates=new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(5),event->refreshStatus()));
        statusUpdates.setCycleCount(javafx.animation.Animation.INDEFINITE);statusUpdates.play();refreshStatus();
        dashboard.setUserData(NavigationPage.DASHBOARD);
        students.setUserData(NavigationPage.STUDENTS);
        plans.setUserData(NavigationPage.PLANS);
        classes.setUserData(NavigationPage.CLASSES);
        sessions.setUserData(NavigationPage.SESSIONS);
        updatePermissions(user.passwordChangeRequired());
        if (user.passwordChangeRequired()) showAccount();
        else { dashboard.setSelected(true); navigate(NavigationPage.DASHBOARD); }
    }

    private void updatePermissions(boolean passwordChangeRequired) {
        for (var button : new ToggleButton[]{dashboard, students, plans, classes, sessions}) {
            boolean allowed = authorization.can(permissionFor((NavigationPage) button.getUserData()));
            button.setDisable(!allowed);
            button.setVisible(passwordChangeRequired || allowed);
            button.setManaged(button.isVisible());
        }
        users.setVisible(authorization.can(Permission.MANAGE_USERS));
        users.setManaged(users.isVisible());
        settings.setVisible(authorization.can(Permission.MANAGE_ACADEMY_SETTINGS));
        settings.setManaged(settings.isVisible());
        boolean terminalAllowed = authorization.can(Permission.MANAGE_BIOMETRICS) && authorization.can(Permission.RECORD_ATTENDANCE);
        terminalButton.setVisible(terminalAllowed);
        terminalButton.setManaged(terminalAllowed);
    }

    @FXML private void navigateAction(ActionEvent event) {
        var button = (ToggleButton) event.getSource();
        syncSelection();
        leavePage(button.getText(),()->{button.setSelected(true);navigate((NavigationPage) button.getUserData());});
    }
    private void dashboardDestination(NavigationPage page){
        leavePage(page.title(),()->{
            authorization.require(permissionFor(page));
            var button=switch(page){case DASHBOARD->dashboard;case STUDENTS->students;case PLANS->plans;case CLASSES->classes;case SESSIONS->sessions;};
            button.setSelected(true);navigate(page);
        });
    }
    private void disposeDashboard(){operationsController=null;if(dashboardController!=null){dashboardController.dispose();dashboardController=null;}}
    private void disposeMonitor(){if(monitorController!=null){monitorController.dispose();monitorController=null;}}
    private void replaceContent(javafx.scene.Node node){pageScroll.setFitToHeight("students-root".equals(node.getId()));studentController=null;disposeDashboard();disposeMonitor();monitorCalendar=null;content.getChildren().setAll(node);pageScroll.setVvalue(0);}
    private void showMonitor(){
        authorization.require(Permission.MANAGE_BIOMETRICS);authorization.require(Permission.RECORD_ATTENDANCE);
        if(monitorController!=null)return;
        var page=BiometricMonitorView.create(biometricMonitor,attendanceService,identity,authorization,this::returnFromMonitor);
        calendarContext=contextTitle;calendarParent=contextParent;
        showPageContext("Monitor biométrico",this::returnFromMonitor);
        pageTitle.setText("Monitor biométrico");pageSubtitle.setText("Identificação contínua e frequência em aulas em andamento");
        // Keep the current calendar opening in the scene while covered: its filters,
        // selected row and drafts remain intact, without reviving a retired controller.
        monitorCalendar=content.getChildren().getFirst();monitorCalendar.setVisible(false);monitorCalendar.setManaged(false);
        content.getChildren().add(page.root());monitorController=page.controller();
    }
    private void returnFromMonitor(){
        authorization.require(Permission.VIEW_SESSIONS);
        disposeMonitor();
        if(monitorCalendar==null){navigate(NavigationPage.SESSIONS);return;}
        var calendar=monitorCalendar;monitorCalendar=null;
        content.getChildren().removeIf(node -> node!=calendar);
        calendar.setVisible(true);calendar.setManaged(true);
        showPageContext(calendarContext==null?"Calendário de aulas":calendarContext,calendarParent);
        pageTitle.setText(NavigationPage.SESSIONS.title());pageSubtitle.setText(NavigationPage.SESSIONS.subtitle());
    }

    @FXML private void showUsers() {
        leavePage("Usuários",this::openUsers);
    }
    private void openUsers() {
        authorization.require(Permission.MANAGE_USERS);
        group.selectToggle(null);
        currentPage=null;systemBreadcrumb("Usuários");
        pageTitle.setText("Usuários");syncSelection();
        pageSubtitle.setText("Contas e permissões de acesso");
        replaceContent(userManagement.create());
    }

    @FXML private void accountAction() {
        if(accountController!=null)return;
        leavePage("Minha conta",()->{group.selectToggle(null);showAccount();});
    }

    @FXML private void toggleProfileMenu() {
        if(profileMenu.isShowing()){profileMenu.hide();return;}
        profileMenu.setOnShown(event->{
            var bounds=profileButton.localToScreen(profileButton.getBoundsInLocal());
            if(bounds!=null){profileMenu.setX(bounds.getMaxX()-profileMenu.getWidth());profileMenu.setY(bounds.getMaxY()+4);}
        });
        profileMenu.show(profileButton,javafx.geometry.Side.BOTTOM,0,4);
    }

    @FXML private void settingsAction(){
        if(settingsController!=null)return;
        leavePage("Configurações",()->{
            authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);
            currentPage=null;group.selectToggle(null);
            systemBreadcrumb("Configurações");
            settings.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),true);
            pageTitle.setText("Configurações da Academia");
            pageSubtitle.setText("Gerencie os dados institucionais e as informações operacionais da academia.");
            var page=AcademySettingsView.create(academySettings,biometricDeviceManager,authorization,biometricKeys);settingsController=page.controller();
            if(maintenanceControllers!=null){var maintenance=maintenanceControllers.getObject();page.root().getChildren().add(FxmlViews.load("/fxml/maintenance-settings.fxml",maintenance));settingsController.attachMaintenance(maintenance);}
            replaceContent(page.root());syncSelection();
        });
    }
    /** Abre o terminal do aluno direto do menu lateral, reutilizando a janela existente. */
    @FXML private void terminalAction() {
        if (!authorization.can(Permission.MANAGE_BIOMETRICS) || !authorization.can(Permission.RECORD_ATTENDANCE)) {
            UserFeedback.error(navigation, "Seu usuário não tem permissão para abrir o terminal biométrico.");
            return;
        }
        try { terminal.show(); }
        catch (SecurityException denied) { UserFeedback.error(navigation, UserFeedback.description(denied)); }
    }

    @FXML private void logout() { leavePage("Sair da conta",()->{disposeDashboard();disposeMonitor();terminal.close();stopStatus();if(!biometricMonitor.automaticRun())biometricMonitor.stop();auth.logout();logoutAction.run();}); }
    private void leavePage(String destination,Runnable after) {
        var userController=content.getChildren().stream().map(UserManagementController::from).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if(userController!=null){userController.requestLeave(after);return;}
        var sessionController=content.getChildren().stream().map(TrainingSessionController::from).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if(sessionController!=null){sessionController.requestLeave(destination,after);}
        else if(studentController!=null){
            studentController.requestLeave(destination,()->{studentController=null;after.run();});
        }else if(operationsController!=null){
            operationsController.requestLeave(destination,()->{operationsController=null;after.run();});
        }else if(accountController!=null){
            accountController.requestLeave(destination,()->{accountController=null;account.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),false);after.run();});
        }else if(settingsController!=null){
            settingsController.requestLeave(destination,()->{settingsController=null;settings.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),false);after.run();});
        }else after.run();
    }
    public void requestClose(Runnable after){leavePage("Fechar a aplicação",()->{disposeDashboard();disposeMonitor();terminal.close();stopStatus();biometricMonitor.stop();after.run();});}

    private void navigate(NavigationPage page) {
        authorization.require(permissionFor(page));
        currentPage=page;syncSelection();showPageContext(defaultContext(page),null);
        pageTitle.setText(page.title());
        pageSubtitle.setText(page.subtitle());
        if(page==NavigationPage.DASHBOARD){
            var dashboard=DashboardView.create(dashboardService,this::dashboardDestination,this::settingsAction);
            replaceContent(dashboard.root());dashboardController=dashboard.controller();dashboardController.setEnrollAction(this::enrollStudent);
            if(authorization.can(Permission.VIEW_SESSIONS)){
                operationsController=new OperationalDashboardController(operations,this::openOperationalLesson,terminal::show,this::openOperationalMonitor);
                var operationsNode=FxmlViews.<VBox>load("/fxml/operational-dashboard.fxml",operationsController);
                dashboardController.installOperations(operationsNode);
                operationsController.setSummaryListener(dashboardController::updateOperations);
                operationsController.setUnavailableListener(dashboardController::operationsUnavailable);
            }
            return;
        }
        if(page==NavigationPage.STUDENTS){var studentsPage=studentView.createPage();replaceContent(studentsPage.root());studentController=studentsPage.controller();return;}
        replaceContent(switch (page) {
            case STUDENTS -> studentView.create();
            case CLASSES -> trainingClassView.create();
            case SESSIONS -> trainingSessionView.create(this::showMonitor);
            default -> PlaceholderView.create(page);
        });
    }

    private void openOperationalMonitor(){
        leavePage("Monitor biométrico",()->{sessions.setSelected(true);navigate(NavigationPage.SESSIONS);showMonitor();});
    }
    private void openOperationalLesson(long id){
        leavePage("Conferir aula",()->{
            authorization.require(Permission.VIEW_SESSIONS);sessions.setSelected(true);
            currentPage=NavigationPage.SESSIONS;syncSelection();showPageContext("Gestão de Aula",null);
            pageTitle.setText("Conferência de aula");pageSubtitle.setText("Confira presenças e conclua a aula manualmente");
            replaceContent(trainingSessionView.createFor(id,this::showMonitor));
        });
    }
    private void showAccount() {
        currentPage=null;group.selectToggle(null);systemBreadcrumb("Minha Conta");
        account.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),true);
        auth.requireUser();
        pageTitle.setText("Minha conta");
        pageSubtitle.setText("Perfil e segurança de acesso");
        var account=AccountView.create(auth,profiles,user -> {
            setUser(user);
            updatePermissions(user.passwordChangeRequired());
        });
        accountController=account.controller();
        replaceContent(account.root());syncSelection();
    }

    private void setUser(br.com.wadahouse.model.User user) {
        userName.setText(user.name());
        userRole.setText(user.role().getDisplayName());
        refreshPhoto();
    }

    private void refreshPhoto() {
        long request=++photoRequest,stamp=profiles.sessionStamp();
        var task=new javafx.concurrent.Task<javafx.scene.image.Image>() {
            protected javafx.scene.image.Image call() {
                byte[] bytes=profiles.loadPhoto(stamp).bytes();
                return bytes==null?null:new javafx.scene.image.Image(new java.io.ByteArrayInputStream(bytes),68,68,true,true);
            }
        };
        task.setOnSucceeded(event->{if(!closed&&request==photoRequest&&profiles.isCurrent(stamp))showPhoto(task.getValue());});
        task.setOnFailed(event->{if(!closed&&request==photoRequest&&profiles.isCurrent(stamp))showPhoto(null);});
        var worker=new Thread(task,"appbar-profile-photo");worker.setDaemon(true);worker.start();
    }

    private void showPhoto(javafx.scene.image.Image image) {
        boolean available=image!=null&&!image.isError()&&image.getWidth()>0&&image.getHeight()>0;
        if(available){
            double side=Math.min(image.getWidth(),image.getHeight());
            profilePhoto.setViewport(new javafx.geometry.Rectangle2D((image.getWidth()-side)/2,(image.getHeight()-side)/2,side,side));
        }
        profilePhoto.setImage(available?image:null);
        profilePhoto.setVisible(available);profilePhoto.setManaged(available);
        profileFallback.setVisible(!available);profileFallback.setManaged(!available);
    }
    private String defaultContext(NavigationPage page) {
        return switch(page){case DASHBOARD->"Painel Geral";case STUDENTS->"Alunos Matriculados";case CLASSES->"Turmas e Horários";case SESSIONS->"Calendário de aulas";case PLANS->"Planos e Mensalidades";};
    }
    private void showPageContext(String title,Runnable parent) {
        if(currentPage==null)return;
        contextTitle=title;contextParent=parent;
        var items=new java.util.ArrayList<BreadcrumbController.Item>();
        items.add(new BreadcrumbController.Item("Operacional",null));
        String section=switch(currentPage){case DASHBOARD->"Painel Geral";case STUDENTS->"Alunos";case CLASSES->"Turmas e Horários";case SESSIONS->"Aulas e Frequência";case PLANS->"Planos e Mensalidades";};
        if(!title.equals(section))items.add(new BreadcrumbController.Item(section,parent!=null?parent:()->dashboardDestination(currentPage)));
        items.add(new BreadcrumbController.Item(title,null));breadcrumbsController.show(items);
    }
    private void systemBreadcrumb(String title) {
        breadcrumbsController.show(java.util.List.of(new BreadcrumbController.Item("Sistema",null),new BreadcrumbController.Item(title,null)));
    }
    private void syncSelection() {
        for(var toggle:group.getToggles())toggle.setSelected(toggle.getUserData()==currentPage && currentPage!=null);
        var selected=javafx.css.PseudoClass.getPseudoClass("current-page");
        account.pseudoClassStateChanged(selected,accountController!=null);
        settings.pseudoClassStateChanged(selected,settingsController!=null);
        users.pseudoClassStateChanged(selected,currentPage==null && "Usuários".equals(pageTitle.getText()));
    }
    private void enrollStudent() {
        authorization.require(Permission.WRITE_STUDENTS);
        leavePage("Matricular Aluno",()->{navigate(NavigationPage.STUDENTS);studentController.startEnrollment();});
    }
    private void refreshStatus() {
        if(closed||statusBusy)return;statusBusy=true;
        long stamp=identity.currentGeneration();
        var task=new javafx.concurrent.Task<br.com.wadahouse.service.ApplicationStatusService.Status>() {
            protected br.com.wadahouse.service.ApplicationStatusService.Status call(){return statusService.load();}
        };
        task.setOnSucceeded(event->{statusBusy=false;if(closed||!identity.isCurrent(stamp))return;var s=task.getValue();databaseStatus.setText(s.database());readerStatus.setText(s.reader());monitorStatus.setText(s.monitor());versionStatus.setText(s.version());});
        task.setOnFailed(event->{statusBusy=false;if(closed||!identity.isCurrent(stamp))return;databaseStatus.setText("Estado indisponível — tente novamente");readerStatus.setText("Leitor: estado indisponível");monitorStatus.setText("Monitor: estado indisponível");});
        var worker=new Thread(task,"application-status");worker.setDaemon(true);worker.start();
    }
    private void stopStatus(){closed=true;profileMenu.hide();if(statusUpdates!=null)statusUpdates.stop();}

    private Permission permissionFor(NavigationPage page) {
        return switch (page) {
            case DASHBOARD -> Permission.VIEW_DASHBOARD;
            case STUDENTS -> Permission.READ_STUDENTS;
            case PLANS -> Permission.VIEW_PLANS;
            case CLASSES -> Permission.VIEW_CLASSES;
            case SESSIONS -> Permission.VIEW_SESSIONS;
        };
    }
}
