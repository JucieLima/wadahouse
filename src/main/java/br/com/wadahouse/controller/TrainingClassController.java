package br.com.wadahouse.controller;

import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import static br.com.wadahouse.view.ViewBindings.column;
import static br.com.wadahouse.view.ViewBindings.combo;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.TrainingClassService.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.*;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static br.com.wadahouse.model.Permission.*;

public final class TrainingClassController {
    private final TrainingClassService service;
    private final AuthorizationService authorization;
    private final SessionService session;
    public TrainingClassController(TrainingClassService service,AuthorizationService authorization,SessionService session){
        this.service=service;this.authorization=authorization;this.session=session;generation=session.generation();
    }
    private record Snapshot(List<Summary> classes,List<Summary> destinations,List<WeeklySlot> week,List<User> teachers,List<Student> students,
                            Summary selected,List<TeacherDetails> assigned,List<ClassSchedule> schedules,List<EnrollmentDetails> enrollments) { }

    private enum ScheduleChoice {
        EDIT("Editar"), DELETE("Excluir"), ACTIVATE("Ativar"), DEACTIVATE("Desativar");
        private final String label;
        ScheduleChoice(String label){this.label=label;}
        @Override public String toString(){return label;}
    }
    private final ObservableSet<Long> checkedSchedules=FXCollections.observableSet(new LinkedHashSet<>());
    private final Map<Long,BooleanProperty> scheduleChecks=new HashMap<>();
    private AutoCompleteComboBox<Student> studentAutocomplete;
    private final long generation;
    private Long selectedId,scheduleId;
    private boolean rendering,retired;

    @FXML private VBox root,dataForm,teacherActions,scheduleActions,enrollmentActions;
    @FXML private FlowPane scheduleBatch;
    @FXML private TabPane tabs;
    @FXML private Button freshButton,saveScheduleButton;
    @FXML private TableView<Summary> table;
    @FXML private TableView<TeacherDetails> teacherTable;
    @FXML private TableView<ClassSchedule> scheduleTable;
    @FXML private TableView<EnrollmentDetails> enrollmentTable;
    @FXML private TableView<WeeklySlot> weekTable;
    @FXML private TableColumn<ClassSchedule,Boolean> scheduleMarkColumn;
    @FXML private Label message,selection,scheduleMode,scheduleNotice;
    @FXML private TextField search,modalityFilter,name,description,modality,level,capacity,start,end,notes;
    @FXML private ComboBox<User> teacherFilter,teacher;
    @FXML private ComboBox<String> activeFilter;
    @FXML private CheckBox active,responsible;
    @FXML private ComboBox<DayOfWeek> day;
    @FXML private ComboBox<ScheduleChoice> scheduleAction;
    @FXML private ComboBox<Student> student;
    @FXML private ComboBox<Summary> target;
    @FXML private TableColumn<Summary,String> classNameColumn,classModalityColumn,classLevelColumn,classTeacherColumn,classEnrolledColumn,classCapacityColumn,classVacanciesColumn,classStatusColumn;
    @FXML private TableColumn<TeacherDetails,String> teacherNameColumn,teacherRoleColumn,teacherStatusColumn,teacherAssignedColumn,teacherEndedColumn;
    @FXML private TableColumn<ClassSchedule,String> scheduleDayColumn,scheduleStartColumn,scheduleEndColumn,scheduleStatusColumn,scheduleVersionColumn;
    @FXML private TableColumn<EnrollmentDetails,String> enrollmentStudentColumn,enrollmentStatusColumn,enrollmentStartColumn,enrollmentEndColumn,enrollmentNotesColumn;
    @FXML private TableColumn<WeeklySlot,String> weekDayColumn,weekStartColumn,weekEndColumn,weekClassColumn,weekTeachersColumn;
    @FXML private void initialize(){
        br.com.wadahouse.view.BrazilianDates.chronological(teacherAssignedColumn);br.com.wadahouse.view.BrazilianDates.chronological(teacherEndedColumn);br.com.wadahouse.view.BrazilianDates.chronological(enrollmentStartColumn);br.com.wadahouse.view.BrazilianDates.chronological(enrollmentEndColumn);
        authorization.require(VIEW_CLASSES);
        activeFilter.getItems().setAll("Todas","Ativas","Inativas");activeFilter.getSelectionModel().selectFirst();
        combo(teacherFilter,u -> u==null?"Todos os professores":u.name());
        combo(teacher,u -> u==null?"Selecione um professor":u.name()+" ("+u.username()+")");
        combo(day,d -> d==null?"Dia da semana":dayName(d));
        combo(student,s -> s==null?"Selecione um aluno ativo":s.fullName()+" (#"+s.id()+")");
        combo(target,s -> s==null?"Turma de destino":s.trainingClass().name());
        studentAutocomplete=new AutoCompleteComboBox<>(student,Student::fullName);
        day.getItems().setAll(DayOfWeek.values());day.setValue(DayOfWeek.MONDAY);
        scheduleTable.setEditable(authorization.can(MANAGE_CLASS_SCHEDULES));
        scheduleMarkColumn.setCellValueFactory(cell -> scheduleCheck(cell.getValue().id()));
        scheduleMarkColumn.setCellFactory(CheckBoxTableCell.forTableColumn(scheduleMarkColumn));
        checkedSchedules.addListener((javafx.collections.SetChangeListener<Long>) change -> updateScheduleActions());
        column(classNameColumn,s -> s.trainingClass().name());
        column(classModalityColumn,s -> s.trainingClass().modality());
        column(classLevelColumn,s -> s.trainingClass().level());
        column(classTeacherColumn,Summary::responsible);
        column(classEnrolledColumn,s -> ""+s.enrolled());
        column(classCapacityColumn,s -> s.trainingClass().capacity()==null?"Sem limite":s.trainingClass().capacity().toString());
        column(classVacanciesColumn,s -> s.vacancies()==null?"Sem limite":s.vacancies().toString());
        column(classStatusColumn,s -> s.trainingClass().active()?"Ativa":"Inativa");
        column(teacherNameColumn,t -> t.user().name());
        column(teacherRoleColumn,t -> t.assignment().responsible()?"Responsável":"Auxiliar");
        column(teacherStatusColumn,t -> t.assignment().active()?"Vigente":"Encerrada");
        column(teacherAssignedColumn,t -> instant(t.assignment().assignedAt()));
        column(teacherEndedColumn,t -> instant(t.assignment().endedAt()));
        column(scheduleDayColumn,s -> dayName(s.day()));
        column(scheduleStartColumn,s -> s.start().toString());
        column(scheduleEndColumn,s -> s.end().toString());
        column(scheduleStatusColumn,s -> s.active()?"Ativo":"Inativo / versão anterior");
        column(scheduleVersionColumn,s -> "#"+s.id());
        column(enrollmentStudentColumn,e -> e.student().fullName());
        column(enrollmentStatusColumn,e -> e.enrollment().active()?"Ativa":"Encerrada");
        column(enrollmentStartColumn,e -> instant(e.enrollment().enrolledAt()));
        column(enrollmentEndColumn,e -> instant(e.enrollment().endedAt()));
        column(enrollmentNotesColumn,e -> e.enrollment().notes());
        column(weekDayColumn,s -> dayName(s.schedule().day()));
        column(weekStartColumn,s -> s.schedule().start().toString());
        column(weekEndColumn,s -> s.schedule().end().toString());
        column(weekClassColumn,WeeklySlot::className);
        column(weekTeachersColumn,WeeklySlot::teachers);
        visible(freshButton,authorization.can(MANAGE_CLASSES));dataForm.setDisable(!authorization.can(MANAGE_CLASSES));
        visible(teacherActions,authorization.can(MANAGE_CLASSES));visible(scheduleActions,authorization.can(MANAGE_CLASS_SCHEDULES));
        visible(scheduleBatch,authorization.can(MANAGE_CLASS_SCHEDULES));visible(enrollmentActions,authorization.can(MANAGE_CLASS_ENROLLMENTS));
        scheduleNotice.textProperty().bind(message.textProperty());
        table.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {if(!rendering && b!=null)load(b.trainingClass().id(),"Turma selecionada.",false);});
        scheduleTable.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {if(b!=null)editSchedule(b);else {scheduleId=null;updateScheduleActions();}});
        root.sceneProperty().addListener((o,a,b) -> {if(a!=null && b==null)retired=true;});
        tabs.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(b!=null)root.fireEvent(new PageContextEvent(switch(b.getText()){case "Horários"->"Gerenciar Horários";default->b.getText();},()->tabs.getSelectionModel().selectFirst()));});
        clearDetails();load(null,"");
    }
    @FXML private void refresh(){load(selectedId,"Listagem atualizada.");}
    @FXML private void freshClass(){selectedId=null;rendering=true;table.getSelectionModel().clearSelection();rendering=false;clearDetails();}
    @FXML private void addSchedule(){saveSchedule(false);}
    @FXML private void saveScheduleChanges(){saveSchedule(true);}
    @FXML private void cleanSchedule(){clearScheduleEditor();message.setText("Formulário limpo. Preencha os dados para adicionar um novo horário.");}
    private long loadSequence;
    private void load(Long id,String notice){load(id,notice,true);}
    private void load(Long id,String notice,boolean blocking) {
        load(id,notice,blocking,false);
    }
    private void load(Long id,String notice,boolean blocking,boolean justSaved) {
        long request=++loadSequence;
        String query=search.getText(),modality=modalityFilter.getText(); User teacher=teacherFilter.getValue();
        Boolean enabled=switch(activeFilter.getSelectionModel().getSelectedIndex()){case 1 -> true; case 2 -> false; default -> null;};
        selectionQuery(blocking,() -> {
            var rows=service.list(new Filter(query,modality,teacher==null?null:teacher.id(),enabled));
            var selected=id==null?null:rows.stream().filter(s -> s.trainingClass().id().equals(id)).findFirst().orElse(null);
            if(selected==null&&id!=null&&justSaved)selected=service.details(id);
            long classId=selected==null?0:selected.trainingClass().id();
            return new Snapshot(rows,service.list(new Filter("","",null,true)),service.weeklySchedule(),authorization.can(MANAGE_CLASSES)?service.teacherOptions():List.of(authorization.currentUser()),
                    authorization.can(MANAGE_CLASS_ENROLLMENTS)?service.studentOptions():List.of(),selected,
                    selected==null?List.of():service.teachers(classId,true),selected==null?List.of():service.currentSchedules(classId),
                    selected==null?List.of():service.enrollments(classId,true));
        },snapshot -> {
            if(request!=loadSequence)return;
            rendering=true;
            table.getItems().setAll(snapshot.classes()); weekTable.getItems().setAll(snapshot.week());
            User filterUser=teacherFilter.getValue(); teacherFilter.getItems().clear(); teacherFilter.getItems().add(null); teacherFilter.getItems().addAll(snapshot.teachers()); teacherFilter.setValue(filterUser);
            options(this.teacher,snapshot.teachers()); studentAutocomplete.setItems(snapshot.students());
            target.getItems().setAll(serviceFreeTargets(snapshot.destinations(),id)); target.getSelectionModel().clearSelection();
            clearDetails();
            if(snapshot.selected()!=null) {
                Summary selected=snapshot.selected(); var c=selected.trainingClass(); selectedId=c.id();
                if(snapshot.classes().stream().anyMatch(row->row.trainingClass().id().equals(c.id())))table.getSelectionModel().select(selected);
                else table.getSelectionModel().clearSelection();
                name.setText(c.name()); description.setText(c.description()); this.modality.setText(c.modality());
                level.setText(c.level()); capacity.setText(c.capacity()==null?"":c.capacity().toString()); active.setSelected(c.active());
                selection.setText("Turma: "+c.name()+" • "+selected.enrolled()+" aluno(s) • Capacidade: "+(c.capacity()==null?"Sem limite":c.capacity())
                        +" • Vagas: "+(selected.vacancies()==null?"Sem limite":selected.vacancies()));
                teacherTable.getItems().setAll(snapshot.assigned()); scheduleTable.getItems().setAll(snapshot.schedules()); enrollmentTable.getItems().setAll(snapshot.enrollments());
            }
            updateScheduleActions();
            rendering=false; message.setText(notice+" "+snapshot.classes().size()+" turma(s).");
            if(justSaved&&snapshot.selected()!=null&&snapshot.classes().stream().noneMatch(row->row.trainingClass().id().equals(id)))
                message.setText(notice+" A turma salva não aparece nos filtros atuais. Os filtros foram preservados; você pode continuar configurando a turma abaixo ou ajustar a pesquisa.");
        });
    }
    private <T>void selectionQuery(boolean blocking,Callable<T> work,java.util.function.Consumer<T> success){
        if(blocking){run(work,success);return;}
        long request=loadSequence;
        dataForm.setDisable(true);tabs.getTabs().stream().skip(1).forEach(tab->tab.setDisable(true));
        AsyncAction.query(root,message,work,value->{if(current()&&request==loadSequence){releaseSelection();success.accept(value);}},failure->{if(current()&&request==loadSequence){releaseSelection();error(UserFeedback.description(failure));}});
    }
    private void releaseSelection(){dataForm.setDisable(!authorization.can(MANAGE_CLASSES));tabs.getTabs().stream().skip(1).forEach(tab->tab.setDisable(false));}
    private List<Summary> serviceFreeTargets(List<Summary> rows,Long id) {
        return rows.stream().filter(s -> s.trainingClass().active() && !s.trainingClass().id().equals(id)).toList();
    }
    private void clearDetails() {
        selectedId=null; scheduleId=null; name.clear(); description.clear(); modality.clear(); level.clear(); capacity.clear(); active.setSelected(true);
        teacherTable.getItems().clear(); scheduleTable.getItems().clear(); enrollmentTable.getItems().clear(); start.clear(); end.clear();
        selection.setText("Selecione uma turma ou preencha os dados de uma nova turma.");
        checkedSchedules.clear();scheduleChecks.clear();clearScheduleEditor();
    }
    private boolean requireClass() { if(selectedId!=null)return true; error("Selecione uma turma salva."); return false; }
    @FXML private void saveClass() {
        try {
            Integer limit=capacity.getText().isBlank()?null:Integer.valueOf(capacity.getText().strip());
            var input=new TrainingClass(selectedId,name.getText(),description.getText(),modality.getText(),level.getText(),limit,active.isSelected(),null,null);
            if(selectedId!=null && !confirm("Salvar turma","Salvar as alterações da turma? Desativar preserva alunos, professores e horários."))return;
            runWithConflicts(approved -> service.save(input,approved),saved -> load(saved.id(),"Turma salva com sucesso.",true,true),Set.of());
        } catch(NumberFormatException e) { error("Capacidade deve ser um número inteiro positivo ou ficar vazia."); }
    }
    @FXML private void addTeacher() {
        if(!requireClass())return; User u=teacher.getValue(); if(u==null){error("Selecione um professor.");return;}
        long id=selectedId; boolean primary=responsible.isSelected();
        if(confirm("Associar professor","Associar "+u.name()+" à turma selecionada?")) changeWithConflicts(approved -> service.assignTeacher(id,u.id(),primary,approved),"Professor associado.");
    }
    @FXML private void primaryTeacher() {
        var row=teacherTable.getSelectionModel().getSelectedItem(); if(row==null || !row.assignment().active()){error("Selecione uma atuação vigente.");return;}
        if(confirm("Professor responsável","Definir "+row.user().name()+" como responsável? O responsável anterior passará a auxiliar."))
            change(() -> {service.setResponsible(row.assignment().id());return true;},"Responsável atualizado.");
    }
    @FXML private void endTeacher() {
        var row=teacherTable.getSelectionModel().getSelectedItem(); if(row==null || !row.assignment().active()){error("Selecione uma atuação vigente.");return;}
        if(confirm("Encerrar atuação","Encerrar a atuação de "+row.user().name()+" nesta turma, preservando o histórico?"))
            change(() -> {service.endTeacher(row.assignment().id());return true;},"Atuação encerrada.");
    }
    private BooleanProperty scheduleCheck(long id) {
        return scheduleChecks.computeIfAbsent(id,key -> {
            BooleanProperty property=new SimpleBooleanProperty(checkedSchedules.contains(key));
            property.addListener((o,a,b) -> {if(b)checkedSchedules.add(key);else checkedSchedules.remove(key);});
            return property;
        });
    }
    private void updateScheduleActions() {
        saveScheduleButton.setDisable(scheduleId==null || selectedId==null || !authorization.can(MANAGE_CLASS_SCHEDULES));
        ScheduleChoice previous=scheduleAction.getValue();
        List<ScheduleChoice> choices=new ArrayList<>(List.of(ScheduleChoice.EDIT,ScheduleChoice.DELETE));
        var marked=scheduleTable.getItems().stream().filter(row -> checkedSchedules.contains(row.id())).toList();
        if(marked.stream().anyMatch(row -> !row.active()))choices.add(ScheduleChoice.ACTIVATE);
        if(marked.stream().anyMatch(ClassSchedule::active))choices.add(ScheduleChoice.DEACTIVATE);
        scheduleAction.getItems().setAll(choices);
        if(choices.contains(previous))scheduleAction.setValue(previous);else scheduleAction.getSelectionModel().clearSelection();
    }
    private void editSchedule(ClassSchedule row) {
        scheduleId=row.id();day.setValue(row.day());start.setText(row.start().toString());end.setText(row.end().toString());
        scheduleMode.setText("Editando horário #"+row.id()+" • "+(row.active()?"Ativo":"Inativo")+". Use Salvar alterações para atualizar este horário.");
        updateScheduleActions();
    }
    private void clearScheduleEditor() {
        scheduleId=null;scheduleTable.getSelectionModel().clearSelection();start.clear();end.clear();
        scheduleMode.setText("Novo horário: preencha o dia e as horas e clique em Adicionar horário.");updateScheduleActions();
    }
    private void saveSchedule(boolean editing) {
        if(!requireClass())return;
        if(editing && scheduleId==null){information("Selecione um horário para editar. Para incluir, use Adicionar horário.");return;}
        try {
            LocalTime initial=parseTime(start.getText()),finish=parseTime(end.getText());DayOfWeek weekday=day.getValue();long id=selectedId;
            Long version=editing?scheduleId:null;
            if(version!=null && !confirm("Alterar horário","Salvar as alterações do horário selecionado? A versão anterior será preservada no histórico."))return;
            changeWithConflicts(approved -> service.saveSchedule(version,id,weekday,initial,finish,approved),editing?"Horário atualizado com sucesso.":"Horário adicionado com sucesso.");
        } catch(DateTimeException e){error("Informe horários completos e válidos no formato HH:mm (por exemplo, 19:00).");}
    }
    @FXML private void applyScheduleAction() {
        if(checkedSchedules.isEmpty()){information("Marque pelo menos um horário na coluna Selecionar antes de aplicar uma ação.");return;}
        ScheduleChoice action=scheduleAction.getValue();
        if(action==null){information("Escolha a ação que deseja aplicar aos horários marcados.");return;}
        var marked=scheduleTable.getItems().stream().filter(row -> checkedSchedules.contains(row.id())).toList();
        if(action==ScheduleChoice.EDIT){
            if(marked.size()!=1){information("Para editar, marque apenas um horário. As outras ações podem usar vários horários.");return;}
            scheduleTable.getSelectionModel().select(marked.getFirst());editSchedule(marked.getFirst());
            message.setText("Horário selecionado para edição. Ajuste os campos e use Salvar alterações.");return;
        }
        if(!requireClass())return;
        String details=marked.stream().map(row -> dayName(row.day())+" "+row.start()+"–"+row.end()).collect(java.util.stream.Collectors.joining("\n"));
        String question=action==ScheduleChoice.DELETE?"Excluir os horários marcados da programação? O registro histórico será preservado.":"Aplicar "+action+" aos horários marcados?";
        if(!confirm(action+" horários",question+"\n\n"+details))return;
        long id=selectedId;Set<Long> ids=Set.copyOf(checkedSchedules);
        var operation=switch(action){case ACTIVATE -> TrainingClassService.ScheduleAction.ACTIVATE;case DEACTIVATE -> TrainingClassService.ScheduleAction.DEACTIVATE;default -> TrainingClassService.ScheduleAction.DELETE;};
        runWithConflicts(approved -> service.applyScheduleAction(id,ids,operation,approved),count -> load(id,count+" horário(s) alterado(s). Ação: "+action+"."),Set.of());
    }
    @FXML private void enrollStudent() {
        if(!requireClass())return; Student s=studentAutocomplete.getSelectedItem(); if(s==null){error("Selecione um aluno ativo na lista de sugestões.");return;}
        long id=selectedId; String note=notes.getText();
        if(confirm("Matricular aluno","Matricular "+s.fullName()+" na turma selecionada?")) change(() -> service.enroll(id,s.id(),note),"Aluno matriculado.");
    }
    @FXML private void endEnrollment() {
        var row=enrollmentTable.getSelectionModel().getSelectedItem(); if(row==null || !row.enrollment().active()){error("Selecione uma matrícula ativa.");return;}
        if(confirm("Encerrar matrícula","Encerrar a matrícula de "+row.student().fullName()+", preservando seu histórico?"))
            change(() -> {service.endEnrollment(row.enrollment().id());return true;},"Matrícula encerrada.");
    }
    @FXML private void transfer() {
        var row=enrollmentTable.getSelectionModel().getSelectedItem(); Summary destination=target.getValue();
        if(row==null || !row.enrollment().active() || destination==null){error("Selecione uma matrícula ativa e a turma de destino.");return;}
        String note=notes.getText();
        if(confirm("Transferir matrícula","Transferir "+row.student().fullName()+" para "+destination.trainingClass().name()+"? A matrícula de origem será encerrada."))
            change(() -> service.transfer(row.enrollment().id(),destination.trainingClass().id(),note),"Transferência concluída.");
    }
    private <T> void change(Callable<T> work,String notice) {Long id=selectedId;run(work,ignored -> load(id,notice));}
    private <T> void changeWithConflicts(Function<Set<Long>,T> work,String notice) {Long id=selectedId;runWithConflicts(work,ignored -> load(id,notice),Set.of());}
    private boolean current(){return !retired && generation==session.generation() && authorization.can(VIEW_CLASSES);}
    private <T> void run(Callable<T> work,Consumer<T> success) {
        if(retired)return;
        AsyncAction.run(root,message,work,value -> {if(current())success.accept(value);},failure -> {if(current())error(UserFeedback.description(failure));});
    }
    private <T> void runWithConflicts(Function<Set<Long>,T> work,Consumer<T> success,Set<Long> approved) {
        if(retired)return;
        AsyncAction.run(root,message,() -> work.apply(approved),value -> {if(current())success.accept(value);},failure -> {
            if(!current())return;
            if(failure instanceof ScheduleConflictException conflict){
                String details=conflict.conflicts().stream().map(c -> c.className()+" • "+dayName(c.day())+" "+c.start()+"–"+c.end()
                        +(c.sharedTeacher()?" (professor compartilhado)":"")).collect(java.util.stream.Collectors.joining("\n"));
                if(confirm("Conflito entre turmas","Os horários abaixo se sobrepõem à programação de outra turma:\n\n"+details+"\n\nDeseja prosseguir mesmo assim?")){
                    Set<Long> accepted=new HashSet<>(approved);accepted.addAll(conflict.scheduleIds());runWithConflicts(work,success,Set.copyOf(accepted));
                }
            }else error(UserFeedback.description(failure));
        });
    }
    private void error(String text){message.setText(text);UserFeedback.error(root,text);}
    private void information(String text){message.setText(text);UserFeedback.information(root,text);}
    private boolean confirm(String title,String text){
        br.com.wadahouse.view.AppDialog alert=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,text,ButtonType.CANCEL,ButtonType.OK);alert.setTitle(title);alert.setHeaderText(title);
        alert.getDialogPane().setId("class-confirmation");alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        if(root.getScene()!=null)alert.initOwner(root.getScene().getWindow());
        boolean accepted=alert.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;
        if(!accepted)message.setText("Operação cancelada. Nenhuma alteração foi realizada.");return accepted;
    }

    private static <T> void options(ComboBox<T> combo,List<T> values) { T selected=combo.getValue();combo.getItems().setAll(values);if(values.contains(selected))combo.setValue(selected);else combo.getSelectionModel().clearSelection(); }
    private static LocalTime parseTime(String value) { return LocalTime.parse(value.strip(),DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)); }
    private String instant(Instant value) { return value==null?"—":br.com.wadahouse.view.BrazilianDates.instant(value,service.academyZone()); }
    private static String dayName(DayOfWeek day) { return day.getDisplayName(TextStyle.FULL,Locale.forLanguageTag("pt-BR")); }
    private static void visible(javafx.scene.Node node,boolean value){node.setVisible(value);node.setManaged(value);}
}
