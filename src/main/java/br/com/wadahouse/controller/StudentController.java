package br.com.wadahouse.controller;
import br.com.wadahouse.model.Belt;
import br.com.wadahouse.model.Student;
import br.com.wadahouse.service.StudentService;
import br.com.wadahouse.service.AuthorizationService;
import br.com.wadahouse.model.Permission;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import static br.com.wadahouse.view.ViewBindings.column;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
/** Coordena controles e operações assíncronas; validações e persistência ficam no serviço. */
@Component
@Scope("prototype")
public class StudentController {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private final StudentService service;
    private final AuthorizationService authorization;
    @FXML private VBox studentForm;
    @FXML private VBox studentsRoot;
    @FXML private TableView<Student> studentTable;
    @FXML private TextField search, fullName, phone, email;
    @FXML private DatePicker birthDate, enrollmentDate;
    @FXML private ComboBox<Belt> belt;
    @FXML private ComboBox<String> status, statusFilter;
    @FXML private Label message, formTitle;
    @FXML private Button deactivate;
    @FXML private TableColumn<Student, String> studentNameColumn,phoneColumn,emailColumn,birthColumn,beltColumn,enrollmentDateColumn,studentStatusColumn;
    private Long editingId;
    private java.util.List<Object> savedForm;
    private boolean promptOpen,enrollAfterLoad,savingStudent,retired;
    @FXML private StudentBiometricController biometricSectionController;
    @FXML private VBox notificationsSlot;
    @FXML private TabPane studentTabs;
    @FXML private Tab dataTab,biometricTab,notificationsTab;
    @FXML private Label contextName,contextDetails;
    private Student selectedStudent;
    private boolean restoringSelection,biometricBusy;
    public StudentController(StudentService service, AuthorizationService authorization) {
        this.service = service;
        this.authorization = authorization;
    }
    @FXML
    private void initialize() {
        authorization.require(Permission.READ_STUDENTS);
        studentsRoot.sceneProperty().addListener((o,a,b)->{if(a!=null&&b==null)retired=true;});
        studentForm.setVisible(authorization.can(Permission.WRITE_STUDENTS));
        studentForm.setManaged(studentForm.isVisible());
        belt.getItems().addAll(Belt.values());
        // A opção vazia mantém a faixa como campo opcional.
        belt.getItems().addFirst(null);
        status.getItems().setAll("Ativo", "Inativo");
        statusFilter.getItems().setAll("Todos", "Ativos", "Inativos");
        statusFilter.getSelectionModel().selectFirst();
        configureDate(birthDate);
        configureDate(enrollmentDate);
        column(studentNameColumn, Student::fullName);
        column(phoneColumn, Student::phone);
        column(emailColumn, Student::email);
        column(birthColumn, student -> format(student.birthDate()));
        column(beltColumn, student -> student.belt() == null ? "" : student.belt().toString());
        column(enrollmentDateColumn, student -> format(student.enrollmentDate()));
        column(studentStatusColumn, student -> student.active() ? "Ativo" : "Inativo");
        studentTable.getSelectionModel().selectedItemProperty().addListener((observable, old, student) -> {
            if(restoringSelection || student==null)return;
            if(biometricBusy){javafx.application.Platform.runLater(()->restoreSelection(selectedStudent));return;}
            if(!java.util.Objects.equals(savedForm,formValue())){
                javafx.application.Platform.runLater(()->restoreSelection(selectedStudent));
                requestLeave("outro aluno",()->{edit(student);restoreSelection(student);});
            }else edit(student);
        });
        clearForm();
        if (authorization.can(Permission.MANAGE_BIOMETRICS)) {
            notificationsSlot.getChildren().setAll(biometricSectionController.notificationsPane());
            studentTabs.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{
                if(b==biometricTab)biometricSectionController.activate();
                if(b==notificationsTab)biometricSectionController.activateNotifications();
            });
            biometricSectionController.setLockStudentControls(locked -> {
                biometricBusy=locked;studentTable.setDisable(locked);search.setDisable(locked);statusFilter.setDisable(locked);
                studentForm.setDisable(locked);dataTab.setDisable(locked);notificationsTab.setDisable(locked);
            });
        } else studentTabs.getTabs().removeAll(biometricTab,notificationsTab);
        // Tabs share the same form/tree. A tab change keeps the draft rather than replacing it.
        refresh();
    }
    @FXML
    private void refresh() { requestLeave("atualizar a listagem",()->load("Listagem atualizada.")); }
    private void load(String notice) {
        load(notice, editingId);
    }
    private void load(String notice, Long selectedId) {
        String term = search.getText();
        Boolean active = switch (statusFilter.getSelectionModel().getSelectedIndex()) {
            case 1 -> true;
            case 2 -> false;
            default -> null;
        };
        run(() -> service.search(term, active), rows -> {
            studentTable.getItems().setAll(rows);
            clearForm();
            // Keep the saved/selected student available to the biometric panel after refreshing rows.
            if (selectedId != null) rows.stream().filter(student -> selectedId.equals(student.id())).findFirst()
                    .ifPresent(student -> studentTable.getSelectionModel().select(student));
            if(selectedId==null)studentsRoot.fireEvent(new br.com.wadahouse.view.PageContextEvent("Alunos Matriculados",null));
            message.setText(notice + " " + rows.size() + " aluno(s) na listagem.");
            if(enrollAfterLoad){enrollAfterLoad=false;newStudent();}
        });
    }
    @FXML
    private void save() {save(null);}
    private void save(Runnable after) {
        try {
            // Converte o texto digitado antes de enviar os dados ao serviço.
            birthDate.commitValue();
            enrollmentDate.commitValue();
        } catch (RuntimeException exception) {
            message.setText("Data inválida. Use dd/MM/aaaa ou deixe o campo vazio.");
            br.com.wadahouse.view.UserFeedback.error(studentsRoot,message.getText());
            return;
        }
        Student input = new Student(editingId, fullName.getText(), phone.getText(), email.getText(),
                birthDate.getValue(), belt.getValue(), enrollmentDate.getValue(),
                status.getSelectionModel().getSelectedIndex() == 0);
        savingStudent=true;
        run(() -> service.save(input), saved -> {savingStudent=false;savedForm=formValue();if(after!=null)after.run();else load("Aluno salvo com sucesso.", saved.id());});
    }
    @FXML
    private void deactivateSelected() {
        if (editingId == null) return;
        long id = editingId;
        requestLeave("inativar o aluno",()->run(() -> { service.deactivate(id); return true; }, ignored -> load("Aluno inativado com sucesso.")));
    }
    @FXML
    private void clearForm() {
        editingId = null;selectedStudent=null;updateContext();
        if (authorization.can(Permission.MANAGE_BIOMETRICS) && biometricSectionController != null) biometricSectionController.selectStudent(null);
        studentTable.getSelectionModel().clearSelection();
        fullName.clear(); phone.clear(); email.clear();
        birthDate.setValue(null);
        birthDate.getEditor().clear();
        enrollmentDate.setValue(LocalDate.now());
        belt.getSelectionModel().clearSelection();
        status.getSelectionModel().selectFirst();
        deactivate.setDisable(true);
        savedForm=formValue();
        formTitle.setText("Novo aluno");
    }
    private void edit(Student student) {
        editingId = student.id();selectedStudent=student;updateContext();
        if (authorization.can(Permission.MANAGE_BIOMETRICS) && biometricSectionController != null) biometricSectionController.selectStudent(student);
        fullName.setText(student.fullName()); phone.setText(student.phone()); email.setText(student.email());
        birthDate.setValue(student.birthDate()); enrollmentDate.setValue(student.enrollmentDate());
        belt.setValue(student.belt()); status.getSelectionModel().select(student.active() ? 0 : 1);
        deactivate.setDisable(!student.active());
        savedForm=formValue();
        formTitle.setText("Editar aluno • " + student.fullName());
        studentsRoot.fireEvent(new br.com.wadahouse.view.PageContextEvent(authorization.can(Permission.WRITE_STUDENTS)?"Editar Aluno":"Alunos Matriculados",this::showList));
    }
    public void startEnrollment(){authorization.require(Permission.WRITE_STUDENTS);if(studentsRoot.isDisabled())enrollAfterLoad=true;else newStudent();}
    @FXML private void newStudent(){if(biometricBusy)return;studentTabs.getSelectionModel().select(dataTab);requestLeave("Matricular Aluno",()->{clearForm();studentsRoot.fireEvent(new br.com.wadahouse.view.PageContextEvent("Matricular Aluno",this::showList));fullName.requestFocus();});}
    private void showList(){requestLeave("Alunos Matriculados",()->{clearForm();studentsRoot.fireEvent(new br.com.wadahouse.view.PageContextEvent("Alunos Matriculados",null));studentTable.requestFocus();});}
    private java.util.List<Object> formValue(){return java.util.Arrays.asList(fullName.getText(),phone.getText(),email.getText(),birthDate.getEditor().getText(),enrollmentDate.getEditor().getText(),belt.getValue(),status.getValue());}
    public void requestLeave(String destination,Runnable after){
        if(biometricBusy){message.setText("Conclua ou cancele a operação biométrica antes de sair.");return;}
        if(savingStudent){message.setText("Aguarde o salvamento do aluno antes de sair.");return;}
        if(!authorization.can(Permission.WRITE_STUDENTS)||java.util.Objects.equals(savedForm,formValue())){after.run();return;}
        if(promptOpen)return;promptOpen=true;
        var save=new ButtonType("Salvar e continuar",ButtonBar.ButtonData.YES);
        var discard=new ButtonType("Descartar",ButtonBar.ButtonData.NO);
        var stay=new ButtonType("Continuar editando",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=new Alert(Alert.AlertType.CONFIRMATION,"Há alterações no cadastro do aluno ainda não salvas. Destino: "+destination+".",save,discard,stay);
        dialog.setTitle("Cadastro não salvo");dialog.setHeaderText("Alterações do aluno");dialog.initOwner(studentsRoot.getScene().getWindow());
        dialog.setOnHidden(event->{promptOpen=false;if(dialog.getResult()==discard){if(selectedStudent==null)clearForm();else edit(selectedStudent);after.run();}else if(dialog.getResult()==save)save(after);});dialog.show();
    }
    private void restoreSelection(Student student){restoringSelection=true;try{if(student==null)studentTable.getSelectionModel().clearSelection();else studentTable.getSelectionModel().select(student);}finally{restoringSelection=false;}}
    private void updateContext(){
        contextName.setText(selectedStudent==null?"Nenhum aluno selecionado":selectedStudent.fullName());
        contextDetails.setText(selectedStudent==null?"Selecione um aluno para acessar seus dados e realizar operações biométricas.":"Faixa: "+(selectedStudent.belt()==null?"Não informada":selectedStudent.belt())+" • "+(selectedStudent.active()?"Ativo":"Inativo"));
    }
    private void configureDate(DatePicker picker) {
        picker.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate value) { return format(value); }
            @Override public LocalDate fromString(String value) {
                return value == null || value.isBlank() ? null : LocalDate.parse(value.strip(), DATE);
            }
        });
        picker.setPromptText("dd/MM/aaaa");
    }
    private static String format(LocalDate date) { return date == null ? "" : DATE.format(date); }
    private <T> void run(Callable<T> work, Consumer<T> success) {
        studentsRoot.setDisable(true);
        message.setText("Aguarde…");
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return work.call(); }
        };
        task.setOnSucceeded(event -> {
            if(retired)return;
            studentsRoot.setDisable(false);
            success.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            savingStudent=false;
            if(retired)return;
            studentsRoot.setDisable(false);
            if (task.getException() instanceof IllegalArgumentException || task.getException() instanceof SecurityException
                    || task.getException() instanceof IllegalStateException) {
                message.setText(task.getException().getMessage());
            } else {
                message.setText("Não foi possível acessar os alunos. Tente novamente.");
                LoggerFactory.getLogger(StudentController.class).error("Falha na operação de alunos", task.getException());
            }
            br.com.wadahouse.view.UserFeedback.error(studentsRoot,message.getText());
        });
        Thread thread = new Thread(task, "student-operation");
        thread.setDaemon(true);
        thread.start();
    }
}
