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
    @FXML private Label pageTitle, pageSubtitle, userName;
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
    private final AcademySettingsService academySettings;
    private AcademySettingsController settingsController;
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
        userName.setText(user.name() + " • " + user.role());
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
        if(accountController!=null||settingsController!=null)group.selectToggle(null);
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
    private void replaceContent(javafx.scene.Node node){disposeDashboard();disposeMonitor();monitorCalendar=null;content.getChildren().setAll(node);}
    private void showMonitor(){
        authorization.require(Permission.MANAGE_BIOMETRICS);authorization.require(Permission.RECORD_ATTENDANCE);
        if(monitorController!=null)return;
        var page=BiometricMonitorView.create(biometricMonitor,attendanceService,identity,authorization,this::returnFromMonitor);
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
        pageTitle.setText(NavigationPage.SESSIONS.title());pageSubtitle.setText(NavigationPage.SESSIONS.subtitle());
    }

    @FXML private void showUsers() {
        leavePage("Usuários",this::openUsers);
    }
    private void openUsers() {
        authorization.require(Permission.MANAGE_USERS);
        group.selectToggle(null);
        pageTitle.setText("Usuários");
        pageSubtitle.setText("Contas e permissões de acesso");
        replaceContent(userManagement.create());
    }

    @FXML private void accountAction() {
        if(accountController!=null)return;
        leavePage("Minha conta",()->{group.selectToggle(null);showAccount();});
    }

    @FXML private void settingsAction(){
        if(settingsController!=null)return;
        leavePage("Configurações",()->{
            authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);
            group.selectToggle(null);
            settings.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),true);
            pageTitle.setText("Configurações da Academia");
            pageSubtitle.setText("Gerencie os dados institucionais e as informações operacionais da academia.");
            var page=AcademySettingsView.create(academySettings,biometricDeviceManager,authorization);settingsController=page.controller();replaceContent(page.root());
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

    @FXML private void logout() { leavePage("Sair da conta",()->{disposeDashboard();disposeMonitor();terminal.close();if(!biometricMonitor.automaticRun())biometricMonitor.stop();auth.logout();logoutAction.run();}); }
    private void leavePage(String destination,Runnable after) {
        if(operationsController!=null){
            operationsController.requestLeave(destination,()->{operationsController=null;after.run();});
        }else if(accountController!=null){
            accountController.requestLeave(destination,()->{accountController=null;account.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),false);after.run();});
        }else if(settingsController!=null){
            settingsController.requestLeave(destination,()->{settingsController=null;settings.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),false);after.run();});
        }else after.run();
    }
    public void requestClose(Runnable after){leavePage("Fechar a aplicação",()->{disposeDashboard();disposeMonitor();terminal.close();biometricMonitor.stop();after.run();});}

    private void navigate(NavigationPage page) {
        authorization.require(permissionFor(page));
        pageTitle.setText(page.title());
        pageSubtitle.setText(page.subtitle());
        if(page==NavigationPage.DASHBOARD){
            var dashboard=DashboardView.create(dashboardService,this::dashboardDestination,this::settingsAction);
            replaceContent(dashboard.root());dashboardController=dashboard.controller();
            if(authorization.can(Permission.VIEW_SESSIONS)){
                operationsController=new OperationalDashboardController(operations,this::openOperationalLesson,terminal::show,this::openOperationalMonitor);
                dashboardController.installOperations(FxmlViews.load("/fxml/operational-dashboard.fxml",operationsController));
            }
            return;
        }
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
            pageTitle.setText("Conferência de aula");pageSubtitle.setText("Confira presenças e conclua a aula manualmente");
            replaceContent(trainingSessionView.createFor(id,this::showMonitor));
        });
    }
    private void showAccount() {
        account.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),true);
        auth.requireUser();
        pageTitle.setText("Minha conta");
        pageSubtitle.setText("Perfil e segurança de acesso");
        var account=AccountView.create(auth,profiles,user -> {
            userName.setText(user.name()+" • "+user.role());
            updatePermissions(user.passwordChangeRequired());
        });
        accountController=account.controller();
        replaceContent(account.root());
    }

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
