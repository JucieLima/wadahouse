package br.com.wadahouse.controller;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static br.com.wadahouse.model.Permission.*;
import static br.com.wadahouse.view.ViewBindings.*;

public final class TrainingSessionController {
    private record Snapshot(List<TrainingSessionService.Listed> lessons,List<TrainingClass> classes,List<User> teachers,List<Student> students) { }
    private record Selected(List<ClassAttendanceService.RosterRow> roster,List<Student> options,List<AcademicEvent> events) { }
    private final TrainingSessionService sessions;
    private final ClassAttendanceService attendance;
    private final AuthorizationService auth;
    private final SessionService identity;
    private final long generation;
    private boolean retired,rendering;
    private TrainingSessionService.Listed selected;
    private Long replacementId;
    private Long initialSession;
    public void setInitialSession(long id){initialSession=id;}
    public void openSession(long id){run(()->sessions.findListed(id),row->{from.setValue(row.session().date());to.setValue(row.session().date());classFilter.setValue(null);teacherFilter.setValue(null);sessionStatus.setValue(null);openAfterLoad=id;load("Aula aguardando conferência.",id);});}
    private Long openAfterLoad;
    private String notice="Consulta atualizada.";
    private Runnable monitorAction;
    @FXML private Button biometricMonitor;
    public void setMonitorAction(Runnable action){monitorAction=action;}
    @FXML private void openBiometricMonitor(){
        if(monitorAction==null){error("Abra o monitor pela janela principal da aplicação.");return;}
        auth.require(MANAGE_BIOMETRICS);auth.require(RECORD_ATTENDANCE);monitorAction.run();
    }
    private AutoCompleteComboBox<Student> pupilSearch,historySearch;
    @FXML private VBox root,managementForm,attendanceForm,managementPage;
    @FXML private TabPane tabs;
    @FXML private TableColumn<TrainingSessionService.Listed,TrainingSessionService.Listed> managementColumn;
    @FXML private FlowPane adminActions;
    @FXML private Label message,selection,replacementLabel,indicators;
    @FXML private DatePicker from,to,date;
    @FXML private ComboBox<TrainingClass> classFilter,classChoice;
    @FXML private ComboBox<User> teacherFilter,teacherChoice;
    @FXML private ComboBox<TrainingSession.Status> sessionStatus;
    @FXML private ComboBox<TrainingSession.Type> type;
    @FXML private ComboBox<ClassAttendance.Status> attendanceStatus,historyStatus;
    @FXML private ComboBox<ClassAttendance.Source> historySource;
    @FXML private ComboBox<Student> pupil,historyPupil;
    @FXML private TextField start,end;
    @FXML private TextArea sessionReason,attendanceReason;
    @FXML private CheckBox markAbsent,exceptional,additionalReplacement;
    @FXML private Button create,reschedule,cancel,startLesson,closeLesson,record,correct,historical;
    @FXML private TableView<TrainingSessionService.Listed> calendar;
    @FXML private TableColumn<TrainingSessionService.Listed,String> dateColumn,classColumn,timeColumn,teacherColumn,statusColumn,typeColumn;
    @FXML private TableView<ClassAttendanceService.RosterRow> roster;
    @FXML private TableColumn<ClassAttendanceService.RosterRow,String> pupilColumn,enrollmentColumn,presenceColumn,sourceColumn,recordedColumn,reasonColumn;
    @FXML private TableView<ClassAttendanceService.HistoryRow> history;
    @FXML private TableColumn<ClassAttendanceService.HistoryRow,String> historyDateColumn,historyClassColumn,historyTimeColumn,historyTeacherColumn,historyPupilColumn,historyPresenceColumn,historySourceColumn,historyReasonColumn,historyOperatorColumn;
    @FXML private TableView<AcademicEvent> events;
    @FXML private TableColumn<AcademicEvent,String> eventDateColumn,eventActionColumn,eventStudentColumn,eventActorColumn,eventBeforeColumn,eventAfterColumn,eventReasonColumn;

    public TrainingSessionController(TrainingSessionService sessions,ClassAttendanceService attendance,AuthorizationService auth,SessionService identity) {
        this.sessions=sessions;this.attendance=attendance;this.auth=auth;this.identity=identity;generation=identity.generation();
    }
    @FXML private void initialize() {
        auth.require(VIEW_SESSIONS);
        visible(biometricMonitor,auth.can(MANAGE_BIOMETRICS) && auth.can(RECORD_ATTENDANCE));
        from.setValue(sessions.today());to.setValue(sessions.today().plusDays(30));date.setValue(sessions.today());
        combo(classFilter,c -> c==null?"Todas as turmas":c.name());combo(classChoice,c -> c==null?"Selecione a turma":c.name());
        combo(teacherFilter,t -> t==null?"Todos os professores":t.name());combo(teacherChoice,t -> t==null?"Selecione o professor":t.name());
        combo(sessionStatus,s -> s==null?"Todas as situações":sessionLabel(s));
        combo(type,t -> t==null?"Tipo":typeLabel(t));
        combo(attendanceStatus,s -> s==null?"Escolha a frequência":presenceLabel(s));combo(historyStatus,s -> s==null?"Presenças e ausências":presenceLabel(s));
        combo(historySource,s -> s==null?"Todas as origens":s==ClassAttendance.Source.MANUAL?"Manual":"Biométrica");
        combo(pupil,s -> s==null?"Selecione o aluno":s.fullName()+" (#"+s.id()+")");combo(historyPupil,s -> s==null?"Todos os alunos":s.fullName()+" (#"+s.id()+")");
        pupilSearch=new AutoCompleteComboBox<>(pupil,Student::fullName);historySearch=new AutoCompleteComboBox<>(historyPupil,Student::fullName);
        sessionStatus.getItems().add(null);sessionStatus.getItems().addAll(TrainingSession.Status.values());
        type.getItems().setAll(TrainingSession.Type.EXTRAORDINARY,TrainingSession.Type.REPLACEMENT);type.getSelectionModel().selectFirst();
        attendanceStatus.getItems().setAll(ClassAttendance.Status.values());attendanceStatus.getSelectionModel().selectFirst();
        historyStatus.getItems().add(null);historyStatus.getItems().addAll(ClassAttendance.Status.values());
        historySource.getItems().add(null);historySource.getItems().addAll(ClassAttendance.Source.values());
        managementColumn.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyObjectWrapper<>(cell.getValue()));
        managementColumn.setCellFactory(column -> new TrainingSessionManagementCell(this::openManagement));
        column(dateColumn,r -> formatDate(r.session().date()));column(classColumn,TrainingSessionService.Listed::className);
        column(timeColumn,r -> interval(r.session()));column(teacherColumn,TrainingSessionService.Listed::teacherName);
        column(statusColumn,r -> sessionLabel(r.session().status()));column(typeColumn,r -> typeLabel(r.session().type()));
        column(pupilColumn,r -> r.student().fullName()+(r.student().active()?"":" (inativo)"));
        column(enrollmentColumn,r -> r.enrolled()?"Matriculado no início da aula":"Participação excepcional");
        column(presenceColumn,r -> r.attendance()==null?"Sem registro":presenceLabel(r.attendance().status()));
        column(sourceColumn,r -> r.attendance()==null?"":r.attendance().source()==ClassAttendance.Source.MANUAL?"Manual":"Biométrica");
        column(recordedColumn,r -> r.attendance()==null?"":formatInstant(r.attendance().recordedAt()));
        column(reasonColumn,r -> r.attendance()==null?"":r.attendance().justification());
        column(historyDateColumn,r -> formatDate(r.session().date()));column(historyClassColumn,ClassAttendanceService.HistoryRow::className);
        column(historyTimeColumn,r -> interval(r.session()));column(historyTeacherColumn,ClassAttendanceService.HistoryRow::teacherName);
        column(historyPupilColumn,r -> r.student().fullName());column(historyPresenceColumn,r -> presenceLabel(r.attendance().status()));
        column(historySourceColumn,r -> r.attendance().source()==ClassAttendance.Source.MANUAL?"Manual":"Biométrica");
        column(historyReasonColumn,r -> r.attendance().justification());column(historyOperatorColumn,ClassAttendanceService.HistoryRow::operator);
        column(eventDateColumn,e -> formatInstant(e.occurredAt()));column(eventActionColumn,e -> actionLabel(e.action()));
        column(eventStudentColumn,e -> e.studentId()==null?"":e.studentId().toString());column(eventActorColumn,e -> "#"+e.actorId());
        column(eventBeforeColumn,e -> friendlyValue(e.previousValue()));column(eventAfterColumn,e -> friendlyValue(e.newValue()));column(eventReasonColumn,AcademicEvent::justification);
        visible(adminActions,auth.can(MANAGE_SESSIONS));visible(managementForm,auth.can(MANAGE_SESSIONS));
        visible(correct,auth.can(CORRECT_ATTENDANCE));visible(historical,false);visible(exceptional,auth.can(CORRECT_ATTENDANCE));
        calendar.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {if(!rendering){selected=b;showSelected();}});
        roster.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {
            if(b!=null){pupil.setValue(b.student());if(b.attendance()!=null)attendanceStatus.setValue(b.attendance().status());attendanceReason.clear();}updateButtons();
        });
        root.sceneProperty().addListener((o,a,b) -> {if(a!=null && b==null)retired=true;});
        tabs.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(b!=null)root.fireEvent(new PageContextEvent(b.getText(),this::backToCalendar));});
        updateButtons();if(initialSession==null)refresh();else openSession(initialSession);
    }
    private void openManagement(TrainingSessionService.Listed lesson) {
        if(lesson==null){error("Selecione uma aula existente para abrir a gestão.");return;}
        if(!auth.can(VIEW_SESSIONS)){error("Seu usuário não tem permissão para consultar aulas.");return;}
        notice="Gestão da aula: "+lesson.className()+" — "+formatDate(lesson.session().date())+" "+interval(lesson.session());
        boolean same=calendar.getSelectionModel().getSelectedItem()==lesson;
        calendar.getSelectionModel().select(lesson);
        if(same)showSelected();
        replacementId=null;replacementLabel.setText("Sem aula original vinculada");
        type.setValue(TrainingSession.Type.EXTRAORDINARY);additionalReplacement.setSelected(false);markAbsent.setSelected(false);
        showManagementPage();message.setText(notice);
    }
    private void showManagementPage(){visible(tabs,false);visible(managementPage,true);root.fireEvent(new PageContextEvent("Gestão de Aula",this::backToCalendar));}
    @FXML private void backToCalendar(){root.fireEvent(new PageContextEvent("Calendário de aulas",null));visible(managementPage,false);visible(tabs,true);tabs.getSelectionModel().selectFirst();message.setText("Calendário de aulas. Use Gerenciar na linha desejada para abrir suas ações.");}
    @FXML private void refresh() {load("Consulta atualizada.",selected==null?null:selected.session().id());}
    private void load(String notice,Long selectedId) {
        this.notice=notice;
        try {
            var filter=filter();
            run(() -> new Snapshot(sessions.list(filter),sessions.classOptions(),sessions.teacherOptions(),attendance.historyStudents()),snapshot -> {
                rendering=true;calendar.getItems().setAll(snapshot.lessons());
                options(classFilter,snapshot.classes(),true);options(classChoice,snapshot.classes(),false);
                options(teacherFilter,snapshot.teachers(),true);options(teacherChoice,snapshot.teachers(),false);
                historySearch.setItems(snapshot.students());
                selected=selectedId==null?null:snapshot.lessons().stream().filter(l -> l.session().id()==selectedId).findFirst().orElse(null);
                calendar.getSelectionModel().select(selected);rendering=false;showSelected();
                message.setText(notice+" "+snapshot.lessons().size()+" aula(s) nos filtros.");
                if(openAfterLoad!=null && selected!=null){openAfterLoad=null;openManagement(selected);}
            });
        }catch(RuntimeException e){error(UserFeedback.description(e));}
    }
    private TrainingSessionService.Filter filter(){return new TrainingSessionService.Filter(from.getValue(),to.getValue(),classFilter.getValue()==null?null:classFilter.getValue().id(),teacherFilter.getValue()==null?null:teacherFilter.getValue().id(),sessionStatus.getValue());}
    private void showSelected() {
        roster.getItems().clear();events.getItems().clear();pupilSearch.setItems(List.of());
        if(selected==null){selection.setText("Use Gerenciar na linha da aula. Para leituras contínuas, abra Monitor biométrico.");updateButtons();return;}
        var chosen=selected;var l=chosen.session();selection.setText(chosen.className()+" — "+formatDate(l.date())+" "+interval(l)+" — "+sessionLabel(l.status()));
        classChoice.getItems().stream().filter(c -> c.id()==l.classId()).findFirst().ifPresent(classChoice::setValue);
        teacherChoice.getItems().stream().filter(t -> t.id()==l.teacherId()).findFirst().ifPresent(teacherChoice::setValue);
        date.setValue(l.date());start.setText(l.start().toString());end.setText(l.end().toString());sessionReason.clear();
        updateButtons();
        run(() -> new Selected(attendance.roster(l.id()),attendance.studentOptions(l.id()),attendance.events(l.id())),rows -> {
            if(selected==null || selected.session().id()!=l.id())return;
            roster.getItems().setAll(rows.roster());pupilSearch.setItems(rows.options());events.getItems().setAll(rows.events());updateButtons();message.setText(notice);
        });
    }
    @FXML private void fresh() {calendar.getSelectionModel().clearSelection();selected=null;replacementId=null;replacementLabel.setText("Sem aula original vinculada");date.setValue(sessions.today());start.clear();end.clear();sessionReason.clear();type.setValue(TrainingSession.Type.EXTRAORDINARY);additionalReplacement.setSelected(false);showSelected();showManagementPage();message.setText("Preencha os dados para criar uma aula extraordinária ou reposição.");}
    @FXML private void prepareReplacement() {
        if(!requireSelection())return;
        if(selected.session().status()!=TrainingSession.Status.CANCELLED){error("Selecione uma aula cancelada para preparar sua reposição.");return;}
        replacementId=selected.session().id();replacementLabel.setText("Reposição da aula #"+replacementId+" — "+selected.className()+" em "+selected.session().date());
        type.setValue(TrainingSession.Type.REPLACEMENT);date.setValue(selected.session().date().plusDays(1));showManagementPage();message.setText("Reposição preparada. Confira data, professor, horário e justificativa; use Criar aula.");
    }
    @FXML private void generate() {
        var f=filter();if(!confirm("Gerar aulas","Gerar aulas de "+f.from()+" a "+f.to()+" para "+(classFilter.getValue()==null?"todas as turmas ativas":classFilter.getValue().name())+"? Aulas já geradas serão preservadas."))return;
        run(() -> sessions.generate(f.from(),f.to(),f.classId()),r -> {
            String detail="Geração concluída: "+r.created()+" criada(s), "+r.ignored()+" ignorada(s), "+r.conflicts()+" conflito(s)."+(r.details().isEmpty()?"":"\n"+String.join("\n",r.details()));
            load(detail,selected==null?null:selected.session().id());message.setText(detail);UserFeedback.information(root,detail);
        });
    }
    private TrainingSessionService.Draft draft() {
        if(classChoice.getValue()==null || teacherChoice.getValue()==null)throw new IllegalArgumentException("Selecione a turma e um professor vigente.");
        try{return new TrainingSessionService.Draft(classChoice.getValue().id(),date.getValue(),LocalTime.parse(start.getText(),java.time.format.DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)),LocalTime.parse(end.getText(),java.time.format.DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)),teacherChoice.getValue().id(),type.getValue(),replacementId,sessionReason.getText(),additionalReplacement.isSelected());}
        catch(java.time.format.DateTimeParseException e){throw new IllegalArgumentException("Informe horários completos e válidos no formato HH:mm.");}
    }
    @FXML private void create() {try {var d=draft();if(confirm("Criar aula","Criar "+typeLabel(d.type())+" de "+classChoice.getValue().name()+" em "+d.date()+" "+d.start()+"–"+d.end()+"?"))conflicts(approved -> sessions.create(d,approved),Set.of());}catch(RuntimeException e){error(UserFeedback.description(e));}}
    @FXML private void reschedule() {if(!requireSelection())return;try {var d=draft();var old=selected.session();if(confirm("Reagendar aula","Reagendar "+selection.getText()+" para "+d.date()+" "+d.start()+"–"+d.end()+"?"))conflicts(approved -> sessions.reschedule(old.id(),old.revision(),d,approved),Set.of());}catch(RuntimeException e){error(UserFeedback.description(e));}}
    @FXML private void cancel() {if(!requireSelection())return;var old=selected.session();String reason=sessionReason.getText();if(confirm("Cancelar aula","Cancelar "+selection.getText()+"? O histórico será preservado."))run(() -> sessions.cancel(old.id(),old.revision(),reason),l -> changed("Aula cancelada.",l.id()));}
    @FXML private void startLesson() {if(!requireSelection())return;var old=selected.session();if(confirm("Iniciar aula","Iniciar "+selection.getText()+"?"))run(() -> sessions.start(old.id(),old.revision()),l -> changed("Aula iniciada.",l.id()));}
    @FXML private void closeLesson() {
        if(!requireSelection())return;long id=selected.session().id();boolean absent=markAbsent.isSelected();String reason=sessionReason.getText();String title=selection.getText();
        run(() -> attendance.previewClose(id),preview -> {
            String detail="Encerrar "+title+"?\nPresenças: "+preview.present()+". Ausências: "+preview.absent()+". Sem registro: "+preview.pending().size()+".\n"+preview.pending().stream().map(Student::fullName).collect(java.util.stream.Collectors.joining(", "))+"\n"+(absent?"Marcar explicitamente os pendentes elegíveis como ausentes.":"Manter pendentes sem registro; eles não viram ausências.");
            if(confirm("Encerrar aula",detail))run(() -> sessions.close(id,preview.session().revision(),absent,reason),l -> changed("Aula encerrada. Ausências existentes e presenças preservadas.",l.id()));
        });
    }
    @FXML private void record() {register(false);}
    @FXML private void historical() {register(true);}
    private void register(boolean historical) {
        if(!requireSelection())return;Student student=pupilSearch.getSelectedItem();if(student==null){error("Selecione um aluno na lista de sugestões.");return;}
        var l=selected.session();var status=attendanceStatus.getValue();String reason=attendanceReason.getText();boolean exception=exceptional.isSelected();
        if(!confirm(historical?"Inclusão histórica administrativa":"Registrar frequência",student.fullName()+" — "+selection.getText()+"\n"+presenceLabel(status)+(exception?"\nParticipação excepcional confirmada; não cria matrícula.":"")+"\nJustificativa: "+reason))return;
        run(() -> historical?attendance.addHistorical(l.id(),l.revision(),student.id(),status,reason,exception):attendance.recordManual(l.id(),l.revision(),student.id(),status,reason,exception),r -> changed("Frequência manual registrada.",l.id()));
    }
    @FXML private void correct() {
        var row=roster.getSelectionModel().getSelectedItem();if(row==null || row.attendance()==null){error("Selecione na tabela uma frequência existente para corrigir.");return;}
        var old=row.attendance();var status=attendanceStatus.getValue();String reason=attendanceReason.getText();
        if(confirm("Corrigir frequência","Corrigir "+row.student().fullName()+" — "+selection.getText()+"\nDe "+presenceLabel(old.status())+" para "+presenceLabel(status)+"?\nJustificativa: "+reason))run(() -> attendance.correct(old.id(),old.revision(),status,reason),r -> changed("Correção administrativa salva com auditoria.",old.sessionId()));
    }
    @FXML private void searchHistory() {
        var f=filter();var student=historySearch.getSelectedItem();
        if(!historyPupil.getEditor().getText().isBlank() && student==null){error("Escolha um aluno nas sugestões ou apague a pesquisa para consultar todos.");return;}
        var query=new ClassAttendanceService.HistoryFilter(f.from(),f.to(),f.classId(),f.teacherId(),student==null?null:student.id(),f.status(),historyStatus.getValue(),historySource.getValue());
        run(() -> attendance.history(query),r -> {history.getItems().setAll(r.rows());var i=r.indicators();indicators.setText("Aulas concluídas: "+i.completedSessions()+" | Presenças: "+i.present()+" | Ausências: "+i.absent()+" | Pendentes sem decisão: "+i.pending()+" | Frequência: "+i.percentage()+". Denominador: "+i.denominator()+" registros explícitos em aulas concluídas; canceladas e futuras excluídas.");message.setText("Histórico atualizado: "+r.rows().size()+" lançamento(s).");});
    }
    private void changed(String notice,long id) {load(notice,id);message.setText(notice);}
    private void conflicts(Function<Set<Long>,TrainingSession> work,Set<Long> approved) {
        AsyncAction.run(root,message,() -> work.apply(approved),l -> {if(current())changed("Aula salva com sucesso.",l.id());},failure -> {
            if(!current())return;
            if(failure instanceof TrainingSessionService.Conflict conflict){String details=String.join("\n",conflict.descriptions());
                if(confirm("Conflito entre aulas",details+"\nDeseja prosseguir mesmo assim?")){var accepted=new HashSet<>(approved);conflict.sessions().forEach(s -> accepted.add(s.id()));conflicts(work,Set.copyOf(accepted));}}
            else error(UserFeedback.description(failure));
        });
    }
    private boolean requireSelection(){if(selected!=null)return true;error("Selecione uma aula na tabela.");return false;}
    private void updateButtons(){var state=selected==null?null:selected.session().status();boolean scheduled=state==TrainingSession.Status.SCHEDULED,running=state==TrainingSession.Status.IN_PROGRESS;
        reschedule.setDisable(!scheduled);cancel.setDisable(!scheduled);startLesson.setDisable(!scheduled || !auth.can(RUN_SESSIONS));closeLesson.setDisable(!running || !auth.can(RUN_SESSIONS));
        record.setDisable(!running || !auth.can(RECORD_ATTENDANCE));historical.setDisable(state!=TrainingSession.Status.COMPLETED);correct.setDisable(!running || roster.getSelectionModel().getSelectedItem()==null || roster.getSelectionModel().getSelectedItem().attendance()==null);
    }
    private boolean current(){return !retired && auth.can(VIEW_SESSIONS) && generation==identity.generation();}
    private <T>void run(Callable<T> work,Consumer<T> success){AsyncAction.run(root,message,work,value -> {if(current())success.accept(value);},failure -> {if(current())error(UserFeedback.description(failure));});}
    private void error(String text){message.setText(text);UserFeedback.error(root,text);}
    private boolean confirm(String title,String text){Alert alert=new Alert(Alert.AlertType.CONFIRMATION,text,ButtonType.CANCEL,ButtonType.OK);alert.setTitle(title);alert.setHeaderText(title);alert.getDialogPane().setId("session-confirmation");if(root.getScene()!=null)alert.initOwner(root.getScene().getWindow());boolean ok=alert.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;if(!ok)message.setText("Operação cancelada. Nenhuma alteração realizada.");return ok;}
    private static <T>void options(ComboBox<T> combo,List<T> values,boolean all){T selected=combo.getValue();combo.getItems().clear();if(all)combo.getItems().add(null);combo.getItems().addAll(values);if(values.contains(selected))combo.setValue(selected);else combo.getSelectionModel().clearSelection();}
    private static void visible(javafx.scene.Node node,boolean value){node.setVisible(value);node.setManaged(value);}
    private static String formatDate(LocalDate date){return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").format(date);}
    private static String formatInstant(Instant instant){return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC).format(instant);}
    private static String actionLabel(String action){return switch(action){case "SYSTEM_STARTED" -> "Início automático";case "PENDING_ASSIGNED" -> "Identificação atribuída";case "GENERATED" -> "Aula gerada";case "CREATED" -> "Aula criada";case "RESCHEDULED" -> "Reagendada";case "STARTED" -> "Iniciada";case "COMPLETED" -> "Encerrada";case "CANCELLED" -> "Cancelada";case "RECORDED" -> "Frequência registrada";case "CORRECTED" -> "Correção administrativa";case "HISTORICAL_INSERT" -> "Inclusão histórica";default -> action;};}
    private static String friendlyValue(String value){return value.replace("IN_PROGRESS","Em andamento").replace("SCHEDULED","Programada").replace("COMPLETED","Encerrada").replace("CANCELLED","Cancelada").replace("PRESENT","Presente").replace("ABSENT","Ausente").replace("MANUAL","Manual").replace("BIOMETRIC","Biométrica").replace("excepcional=false","excepcional=não").replace("excepcional=true","excepcional=sim");}
    private static String interval(TrainingSession l){return l.start()+"–"+l.end();}
    private static String sessionLabel(TrainingSession.Status s){return s==null?"":switch(s){case SCHEDULED -> "Programada";case IN_PROGRESS -> "Em andamento";case COMPLETED -> "Encerrada";case CANCELLED -> "Cancelada";};}
    private static String typeLabel(TrainingSession.Type t){return t==null?"":switch(t){case REGULAR -> "Regular";case EXTRAORDINARY -> "Extraordinária";case REPLACEMENT -> "Reposição";};}
    private static String presenceLabel(ClassAttendance.Status s){return s==null?"Escolha a situação":s==ClassAttendance.Status.PRESENT?"Presente":"Ausente";}
}
