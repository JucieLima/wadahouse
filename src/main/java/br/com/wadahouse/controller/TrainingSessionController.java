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
    private record Snapshot(List<TrainingSessionService.Listed> lessons,List<TrainingClass> classes,List<User> teachers,List<Student> students,TrainingSessionService.Listed focused) { }
    private record Selected(List<ClassAttendanceService.RosterRow> roster,List<AcademicEvent> events,TrainingSessionService.Management details) { }
    private final TrainingSessionService sessions;
    private final ClassAttendanceService attendance;
    private final AuthorizationService auth;
    private final SessionService identity;
    private final long generation;
    private boolean retired,rendering,saving;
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
    private AutoCompleteComboBox<Student> historySearch;
    private boolean loadingDraft;
    private final Map<Long,PresenceDraft> edits=new LinkedHashMap<>();
    private TrainingSessionService.Management baseline;
    @FXML private VBox rosterPage,replacementForm,scheduleTeacherField;
    @FXML private Label formHeading,replacementSummary;
    @FXML private ComboBox<User> ministerChoice,replacementTeacher;
    @FXML private DatePicker replacementDate;
    @FXML private TextField replacementStart,replacementEnd;
    @FXML private TextArea observations,changes,replacementReason;
    @FXML private Button saveChanges,replacementCreate;
    @FXML private CheckBox replacementAdditional;
    @FXML private TableColumn<ClassAttendanceService.RosterRow,ClassAttendanceService.RosterRow> presenceColumn,rosterActions;
    private static final class PresenceDraft {
        final ClassAttendanceService.RosterRow row; ClassAttendance.Status status; String reason;
        PresenceDraft(ClassAttendanceService.RosterRow row){this.row=row;status=row.attendance()==null?null:row.attendance().status();reason=row.attendance()==null?"":row.attendance().justification();}
        boolean changed(){return status!=(row.attendance()==null?null:row.attendance().status()) || !reason.equals(row.attendance()==null?"":row.attendance().justification());}
    }
    private PresenceDraft draftFor(ClassAttendanceService.RosterRow row){return edits.computeIfAbsent(row.student().id(),id->new PresenceDraft(row));}
    private boolean editable(){return selected!=null && selected.session().status()==TrainingSession.Status.IN_PROGRESS && auth.can(RECORD_ATTENDANCE);}
    private String creationBaseline="";
    private String creationState(){return replacementId!=null?Objects.toString(replacementDate.getValue())+replacementStart.getText()+replacementEnd.getText()+Objects.toString(replacementTeacher.getValue())+replacementReason.getText()+replacementAdditional.isSelected():Objects.toString(classChoice.getValue())+Objects.toString(teacherChoice.getValue())+Objects.toString(date.getValue())+start.getText()+end.getText()+sessionReason.getText();}
    private boolean schedulingDirty(){return baseline!=null && baseline.session().status()==TrainingSession.Status.SCHEDULED && managementForm.isVisible() && (!Objects.equals(date.getValue(),baseline.session().date()) || !start.getText().equals(baseline.session().start().toString()) || !end.getText().equals(baseline.session().end().toString()) || !sessionReason.getText().isBlank());}
    private boolean dirty(){return managementPage.isVisible() && !loadingDraft && (schedulingDirty() || edits.values().stream().anyMatch(PresenceDraft::changed) || baseline!=null && (ministerChoice.getValue()!=null && ministerChoice.getValue().id()!=baseline.session().teacherId() || !observations.getText().equals(baseline.session().notes()) || !changes.getText().equals(baseline.changes())) || baseline==null && !creationState().equals(creationBaseline));}
    public void requestLeave(String destination,Runnable after){
        if(saving){UserFeedback.information(root,"Aguarde a operação em andamento antes de sair.");return;}
        if(!dirty()){after.run();return;}
        var save=new ButtonType("Salvar e sair");var discard=new ButtonType("Descartar");var stay=new ButtonType("Permanecer",ButtonBar.ButtonData.CANCEL_CLOSE);
        var alert=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"Há alterações não salvas na aula. Como deseja continuar?",save,discard,stay);alert.initOwner(root.getScene().getWindow());alert.setTitle(destination);
        var answer=alert.showAndWait().orElse(stay);
        if(answer==discard){clearDraft();after.run();}else if(answer==save){if(selected!=null)saveManagement(false,after);else if(replacementId!=null)createReplacement(after);else createNew(after);}
    }
    private void clearDraft(){baseline=null;edits.clear();loadingDraft=true;start.clear();end.clear();sessionReason.clear();replacementReason.clear();loadingDraft=false;}
    public static TrainingSessionController from(javafx.scene.Node node){return (TrainingSessionController)node.getProperties().get(TrainingSessionController.class);}

    @FXML private VBox root,managementForm,managementPage,listingHeader;
    @FXML private TabPane tabs;
    @FXML private TableColumn<TrainingSessionService.Listed,TrainingSessionService.Listed> managementColumn;
    @FXML private FlowPane adminActions;
    @FXML private Label message,selection,indicators;
    @FXML private DatePicker from,to,date;
    @FXML private ComboBox<TrainingClass> classFilter,classChoice;
    @FXML private ComboBox<User> teacherFilter,teacherChoice;
    @FXML private ComboBox<TrainingSession.Status> sessionStatus;
    @FXML private ComboBox<ClassAttendance.Status> historyStatus;
    @FXML private ComboBox<ClassAttendance.Source> historySource;
    @FXML private ComboBox<Student> historyPupil;
    @FXML private TextField start,end;
    @FXML private TextArea sessionReason;
    @FXML private Button create,reschedule,cancel,startLesson,closeLesson;
    @FXML private TableView<TrainingSessionService.Listed> calendar;
    @FXML private TableColumn<TrainingSessionService.Listed,String> dateColumn,classColumn,timeColumn,teacherColumn,statusColumn,typeColumn;
    @FXML private TableView<ClassAttendanceService.RosterRow> roster;
    @FXML private TableColumn<ClassAttendanceService.RosterRow,String> pupilColumn,enrollmentColumn,reasonColumn;
    @FXML private TableView<ClassAttendanceService.HistoryRow> history;
    @FXML private TableColumn<ClassAttendanceService.HistoryRow,String> historyDateColumn,historyClassColumn,historyTimeColumn,historyTeacherColumn,historyPupilColumn,historyPresenceColumn,historySourceColumn,historyReasonColumn,historyOperatorColumn;
    @FXML private TableView<AcademicEvent> events;
    @FXML private TableColumn<AcademicEvent,String> eventDateColumn,eventActionColumn,eventStudentColumn,eventActorColumn,eventBeforeColumn,eventAfterColumn,eventReasonColumn;

    public TrainingSessionController(TrainingSessionService sessions,ClassAttendanceService attendance,AuthorizationService auth,SessionService identity) {
        this.sessions=sessions;this.attendance=attendance;this.auth=auth;this.identity=identity;generation=identity.generation();
    }
    @FXML private void initialize() {
        br.com.wadahouse.view.BrazilianDates.chronological(dateColumn);br.com.wadahouse.view.BrazilianDates.chronological(historyDateColumn);br.com.wadahouse.view.BrazilianDates.chronological(eventDateColumn);
        auth.require(VIEW_SESSIONS);root.getProperties().put(TrainingSessionController.class,this);
        visible(biometricMonitor,auth.can(MANAGE_BIOMETRICS) && auth.can(RECORD_ATTENDANCE));
        for(var picker:java.util.List.of(from,to,date,replacementDate))BrazilianDates.configure(picker);
        from.setValue(sessions.today());to.setValue(sessions.today().plusDays(30));date.setValue(sessions.today());
        combo(classFilter,c -> c==null?"Todas as turmas":c.name());combo(classChoice,c -> c==null?"Selecione a turma":c.name());
        combo(teacherFilter,t -> t==null?"Todos os professores":t.name());combo(teacherChoice,t -> t==null?"Selecione o professor":t.name());
        combo(sessionStatus,s -> s==null?"Todas as situações":sessionLabel(s));
        combo(historyStatus,s -> s==null?"Presenças e ausências":presenceLabel(s));
        combo(historySource,s -> s==null?"Todas as origens":s==ClassAttendance.Source.MANUAL?"Manual":"Biométrica");
        combo(historyPupil,s -> s==null?"Todos os alunos":s.fullName()+" (#"+s.id()+")");
        historySearch=new AutoCompleteComboBox<>(historyPupil,Student::fullName);
        sessionStatus.getItems().add(null);sessionStatus.getItems().addAll(TrainingSession.Status.values());

        historyStatus.getItems().add(null);historyStatus.getItems().addAll(ClassAttendance.Status.values());
        historySource.getItems().add(null);historySource.getItems().addAll(ClassAttendance.Source.values());
        managementColumn.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyObjectWrapper<>(cell.getValue()));
        managementColumn.setCellFactory(column -> new TrainingSessionManagementCell(this::openManagement,this::prepareReplacement,auth.can(MANAGE_SESSIONS)));
        column(dateColumn,r -> formatDate(r.session().date()));column(classColumn,TrainingSessionService.Listed::className);
        column(timeColumn,r -> interval(r.session()));column(teacherColumn,TrainingSessionService.Listed::teacherName);
        column(statusColumn,r -> sessionLabel(r.session().status()));column(typeColumn,r -> typeLabel(r.session().type()));
        column(pupilColumn,r -> r.student().fullName()+(r.student().active()?"":" (inativo)"));
        column(enrollmentColumn,r -> "#"+r.student().id());
        presenceColumn.setCellValueFactory(c->new javafx.beans.property.ReadOnlyObjectWrapper<>(c.getValue()));
        presenceColumn.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(ClassAttendanceService.RosterRow row,boolean empty){super.updateItem(row,empty);setText(null);setGraphic(null);if(empty||row==null)return;
                var d=draftFor(row);var controls=new PresenceControls(d.status,status->{d.status=status;});
                controls.node.setDisable(!editable() || row.attendance()!=null && !auth.can(CORRECT_ATTENDANCE));
                setGraphic(controls.node);
            }
        });
        rosterActions.setCellValueFactory(c->new javafx.beans.property.ReadOnlyObjectWrapper<>(c.getValue()));
        rosterActions.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(ClassAttendanceService.RosterRow row,boolean empty){super.updateItem(row,empty);setText(null);setGraphic(null);if(empty||row==null)return;
                Button button=new Button("Justificar",new org.kordamp.ikonli.javafx.FontIcon("mdi2t-text-box-edit-outline"));button.setDisable(!editable());button.setOnAction(e->justify(row));setGraphic(button);
            }
        });
        combo(ministerChoice,u->u==null?"Selecione o ministrante":u.name()+(u.active()?"":" (inativo)"));combo(replacementTeacher,u->u==null?"Selecione o ministrante":u.name()+(u.active()?"":" (inativo)"));
        classChoice.valueProperty().addListener((o,a,b)->{if(!loadingDraft && selected==null && b!=null)run(()->sessions.defaultTeacher(b.id()),id->{if(classChoice.getValue()==b)teacherChoice.setValue(teacherChoice.getItems().stream().filter(t->Objects.equals(t.id(),id)).findFirst().orElse(null));});});
        column(reasonColumn,r -> draftFor(r).reason);
        column(historyDateColumn,r -> formatDate(r.session().date()));column(historyClassColumn,ClassAttendanceService.HistoryRow::className);
        column(historyTimeColumn,r -> interval(r.session()));column(historyTeacherColumn,ClassAttendanceService.HistoryRow::teacherName);
        column(historyPupilColumn,r -> r.student().fullName());column(historyPresenceColumn,r -> presenceLabel(r.attendance().status()));
        column(historySourceColumn,r -> r.attendance().source()==ClassAttendance.Source.MANUAL?"Manual":"Biométrica");
        column(historyReasonColumn,r -> r.attendance().justification());column(historyOperatorColumn,ClassAttendanceService.HistoryRow::operator);
        column(eventDateColumn,e -> formatInstant(e.occurredAt()));column(eventActionColumn,e -> actionLabel(e.action()));
        column(eventStudentColumn,e -> e.studentId()==null?"":e.studentId().toString());column(eventActorColumn,e -> "#"+e.actorId());
        column(eventBeforeColumn,e -> friendlyValue(e.previousValue()));column(eventAfterColumn,e -> friendlyValue(e.newValue()));column(eventReasonColumn,AcademicEvent::justification);
        visible(adminActions,auth.can(MANAGE_SESSIONS));visible(managementForm,auth.can(MANAGE_SESSIONS));
        calendar.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {if(!rendering){selected=b;if(managementPage.isVisible())showSelected();else loadEvents(b);}});
        root.sceneProperty().addListener((o,a,b) -> {if(a!=null && b==null)retired=true;});
        tabs.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(b!=null)root.fireEvent(new PageContextEvent(b.getText(),this::backToCalendar));});
        updateButtons();if(initialSession==null)refresh();else openSession(initialSession);
    }
    private void openManagement(TrainingSessionService.Listed lesson){openManagement(lesson,()->{});}
    private void openManagement(TrainingSessionService.Listed lesson,Runnable after) {
        if(dirty()){requestLeave("Abrir outra aula",()->openManagement(lesson,after));return;}
        if(lesson==null){error("Selecione uma aula existente para abrir a gestão.");return;}
        if(!auth.can(VIEW_SESSIONS)){error("Seu usuário não tem permissão para consultar aulas.");return;}
        notice="Gestão da aula: "+lesson.className()+" — "+formatDate(lesson.session().date())+" "+interval(lesson.session());
        rendering=true;calendar.getSelectionModel().select(lesson);selected=lesson;rendering=false;
        showSelected(after);
        replacementId=null;
        visible(replacementForm,false);visible(rosterPage,true);visible(managementForm,auth.can(MANAGE_SESSIONS) && lesson.session().status()==TrainingSession.Status.SCHEDULED);formHeading.setText("Gerenciamento da aula");visible(create,false);showManagementPage();message.setText(notice);
    }
    private void showManagementPage(){visible(listingHeader,false);visible(tabs,false);visible(managementPage,true);root.fireEvent(new PageContextEvent("Gestão de Aula",this::backToCalendar));}
    @FXML private void backToCalendar(){requestLeave("Voltar ao calendário",this::showCalendar);}
    private void showCalendar(){clearDraft();root.fireEvent(new PageContextEvent("Calendário de aulas",null));visible(managementPage,false);visible(listingHeader,true);visible(tabs,true);tabs.getSelectionModel().selectFirst();message.setText("Calendário de aulas. Use Gerenciar na linha desejada para abrir suas ações.");}
    @FXML private void refresh() {if(dirty()){requestLeave("Atualizar consulta",this::refresh);return;}load("Consulta atualizada.",selected==null?null:selected.session().id());}
    private void load(String notice,Long selectedId){load(notice,selectedId,()->{});}
    private void load(String notice,Long selectedId,Runnable after) {
        this.notice=notice;
        try {
            var filter=filter();
            run(() -> new Snapshot(sessions.list(filter),sessions.classOptions(),sessions.teacherOptions(),attendance.historyStudents(),selectedId==null?null:sessions.findListed(selectedId)),snapshot -> {
                rendering=true;calendar.getItems().setAll(snapshot.lessons());
                options(classFilter,snapshot.classes(),true);options(classChoice,snapshot.classes(),false);
                options(teacherFilter,snapshot.teachers(),true);options(teacherChoice,snapshot.teachers(),false);options(ministerChoice,snapshot.teachers(),false);options(replacementTeacher,snapshot.teachers(),false);
                historySearch.setItems(snapshot.students());
                selected=snapshot.focused();
                calendar.getSelectionModel().select(selected);rendering=false;
                message.setText(notice+" "+snapshot.lessons().size()+" aula(s) nos filtros.");
                if(openAfterLoad!=null && selected!=null){openAfterLoad=null;openManagement(selected,after);}else showSelected(after);
            });
        }catch(RuntimeException e){error(UserFeedback.description(e));}
    }
    private TrainingSessionService.Filter filter(){return new TrainingSessionService.Filter(BrazilianDates.value(from),BrazilianDates.value(to),classFilter.getValue()==null?null:classFilter.getValue().id(),teacherFilter.getValue()==null?null:teacherFilter.getValue().id(),sessionStatus.getValue());}
    private long eventQuery;
    private void loadEvents(TrainingSessionService.Listed row){
        long request=++eventQuery;events.getItems().clear();if(row==null)return;
        AsyncAction.query(root,message,()->attendance.events(row.session().id()),rows->{if(current()&&request==eventQuery)events.getItems().setAll(rows);},failure->{if(current()&&request==eventQuery)error(UserFeedback.description(failure));});
    }
    private void showSelected(){showSelected(()->{});}
    private void showSelected(Runnable after) {
        loadingDraft=true;baseline=null;edits.clear();roster.getItems().clear();events.getItems().clear();
        if(selected==null){selection.setText("Use Gerenciar na linha da aula. Para leituras contínuas, abra Monitor biométrico.");updateButtons();loadingDraft=false;after.run();return;}
        var chosen=selected;var l=chosen.session();selection.setText(chosen.className()+" — "+formatDate(l.date())+" "+interval(l)+" — "+sessionLabel(l.status())+" — Ministrante: "+chosen.teacherName()+(l.status()==TrainingSession.Status.IN_PROGRESS && (l.date().isBefore(sessions.today()) || l.date().equals(sessions.today()) && l.end().isBefore(LocalTime.now(sessions.zone())))?" — Pendente de encerramento":""));
        classChoice.getItems().stream().filter(c -> c.id()==l.classId()).findFirst().ifPresent(classChoice::setValue);
        teacherChoice.setValue(teacherChoice.getItems().stream().filter(t -> t.id()==l.teacherId()).findFirst().orElse(null));
        date.setValue(l.date());start.setText(l.start().toString());end.setText(l.end().toString());sessionReason.clear();
        if(managementPage.isVisible()){visible(managementForm,auth.can(MANAGE_SESSIONS)&&l.status()==TrainingSession.Status.SCHEDULED);visible(create,false);}
        updateButtons();
        run(() -> new Selected(attendance.roster(l.id()),attendance.events(l.id()),sessions.management(l.id())),rows -> {
            if(selected==null || selected.session().id()!=l.id())return;
            baseline=rows.details();if(!ministerChoice.getItems().contains(baseline.minister()))ministerChoice.getItems().add(baseline.minister());ministerChoice.setValue(baseline.minister());
            observations.setText(l.notes());changes.setText(baseline.changes());roster.getItems().setAll(rows.roster());events.getItems().setAll(rows.events());loadingDraft=false;updateButtons();message.setText(notice);after.run();
        });
    }
    @FXML private void fresh() {requestLeave("Nova aula extraordinária",()->{clearDraft();rendering=true;calendar.getSelectionModel().clearSelection();rendering=false;selected=null;replacementId=null;date.setValue(sessions.today());classChoice.setValue(null);teacherChoice.setValue(null);visible(rosterPage,false);visible(replacementForm,false);visible(managementForm,true);visible(create,true);selection.setText("Nova aula extraordinária");formHeading.setText("Nova aula extraordinária");creationBaseline=creationState();showManagementPage();updateButtons();message.setText("Defina turma, professor, data, horário e motivo da aula adicional.");});}
    private void prepareReplacement(TrainingSessionService.Listed origin) {
        requestLeave("Preparar reposição",()->{if(origin.session().status()!=TrainingSession.Status.CANCELLED){error("Cancele a aula de origem antes de preparar sua reposição.");return;}
            clearDraft();selected=null;replacementId=origin.session().id();replacementSummary.setText("Aula original #"+replacementId+" • "+origin.className()+" • "+formatDate(origin.session().date())+" • "+interval(origin.session())+" • "+origin.teacherName()+" • Cancelada");
            replacementDate.setValue(origin.session().date().plusDays(1));replacementStart.setText(origin.session().start().toString());replacementEnd.setText(origin.session().end().toString());replacementTeacher.setValue(replacementTeacher.getItems().stream().filter(t->t.id()==origin.session().teacherId()).findFirst().orElse(null));replacementAdditional.setSelected(false);
            replacementClassId=origin.session().classId();visible(managementForm,false);visible(rosterPage,false);visible(replacementForm,true);formHeading.setText("Reposição de aula");creationBaseline=creationState();showManagementPage();updateButtons();
        });
    }
    private long replacementClassId;
    @FXML private void createReplacement(){createReplacement(()->{});}
    private void createReplacement(Runnable after){try{
        if(replacementTeacher.getValue()==null)throw new IllegalArgumentException("Selecione o professor da reposição.");
        var d=new TrainingSessionService.Draft(replacementClassId,BrazilianDates.value(replacementDate),parseTime(replacementStart.getText()),parseTime(replacementEnd.getText()),replacementTeacher.getValue().id(),TrainingSession.Type.REPLACEMENT,replacementId,replacementReason.getText(),replacementAdditional.isSelected());
        createDraft(d,after);
    }catch(RuntimeException e){error(UserFeedback.description(e));}}
    private static LocalTime parseTime(String value){try{return LocalTime.parse(value,java.time.format.DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT));}catch(RuntimeException e){throw new IllegalArgumentException("Informe horários completos e válidos no formato HH:mm.");}}
    private void createDraft(TrainingSessionService.Draft d,Runnable after){conflicts(approved->sessions.create(d,approved),Set.of(),after);}
    @FXML private void generate() {
        var f=filter();if(!confirm("Gerar aulas","Gerar aulas de "+BrazilianDates.date(f.from())+" a "+BrazilianDates.date(f.to())+" para "+(classFilter.getValue()==null?"todas as turmas ativas":classFilter.getValue().name())+"? Aulas já geradas serão preservadas."))return;
        write(() -> sessions.generate(f.from(),f.to(),f.classId()),r -> {
            String detail="Geração concluída: "+r.created()+" criada(s), "+r.ignored()+" ignorada(s), "+r.conflicts()+" conflito(s)."+(r.details().isEmpty()?"":"\n"+String.join("\n",r.details()));
            load(detail,selected==null?null:selected.session().id());message.setText(detail);UserFeedback.information(root,detail);
        });
    }
    private TrainingSessionService.Draft draft() {
        if(classChoice.getValue()==null || selected==null && teacherChoice.getValue()==null)throw new IllegalArgumentException("Selecione a turma e um professor ativo.");
        try{return new TrainingSessionService.Draft(classChoice.getValue().id(),BrazilianDates.value(date),LocalTime.parse(start.getText(),java.time.format.DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)),LocalTime.parse(end.getText(),java.time.format.DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)),(selected==null?teacherChoice.getValue().id():ministerChoice.getValue()==null?selected.session().teacherId():ministerChoice.getValue().id()),selected==null?TrainingSession.Type.EXTRAORDINARY:selected.session().type(),null,sessionReason.getText(),false);}
        catch(java.time.format.DateTimeParseException e){throw new IllegalArgumentException("Informe horários completos e válidos no formato HH:mm.");}
    }
    @FXML private void create(){createNew(()->{});}
    private void createNew(Runnable after){try{createDraft(draft(),after);}catch(RuntimeException e){error(UserFeedback.description(e));}}
    @FXML private void reschedule() {saveManagement(false,()->{});}
    @FXML private void cancel() {if(!requireSelection())return;if(baseline!=null && (!observations.getText().equals(baseline.session().notes()) || !changes.getText().equals(baseline.changes()) || ministerChoice.getValue()!=null && ministerChoice.getValue().id()!=baseline.session().teacherId())){requestLeave("Salvar dados antes de cancelar",this::cancel);return;}var old=selected.session();String reason=sessionReason.getText();if(confirm("Cancelar aula","Cancelar "+selection.getText()+"? O histórico será preservado."))write(() -> sessions.cancel(old.id(),old.revision(),reason),l -> changed("Aula cancelada.",l.id()));}
    @FXML private void startLesson() {if(!requireSelection())return;var old=selected.session();if(dirty()){requestLeave("Iniciar aula",this::startLesson);return;}if(confirm("Iniciar aula","Iniciar "+selection.getText()+"?"))write(() -> sessions.start(old.id(),old.revision()),l -> changed("Aula iniciada.",l.id()));}
    @FXML private void saveChanges(){saveManagement(false,()->{});}
    @FXML private void closeLesson(){
        if(!requireSelection())return;
        if(confirm("Encerrar aula","Encerrar "+selection.getText()+"? Os alunos elegíveis sem registro serão marcados como ausentes. As justificativas e presenças existentes serão preservadas."))saveManagement(true,()->{});
    }
    private record Saved(TrainingSession lesson,boolean accessible) { }
    private void saveManagement(boolean close,Runnable after){
        if(!requireSelection() || baseline==null)return;
        long id=selected.session().id(), revision=baseline.session().revision(),teacher=ministerChoice.getValue()==null?baseline.session().teacherId():ministerChoice.getValue().id();
        String notes=observations.getText(), alterations=changes.getText();
        TrainingSessionService.Draft schedule;
        try{schedule=schedulingDirty()?draft():null;}catch(RuntimeException failure){error(UserFeedback.description(failure));return;}
        var updates=edits.values().stream().filter(PresenceDraft::changed).map(d->new TrainingSessionService.AttendanceEdit(d.row.student().id(),d.row.attendance()==null?null:d.row.attendance().id(),d.row.attendance()==null?0:d.row.attendance().revision(),d.status,d.reason)).toList();
        write(()->{var lesson=sessions.saveManagement(id,revision,teacher,notes,alterations,updates,close,schedule);boolean accessible=sessions.list(new TrainingSessionService.Filter(lesson.date(),lesson.date(),null,null,null)).stream().anyMatch(row->row.session().id()==id);return new Saved(lesson,accessible);},result->{clearDraft();if(!result.accessible()){showCalendar();load("Aula salva e atribuída a outro ministrante. Seu acesso foi atualizado.",null,after);}else load(close?"Aula encerrada. Frequências e justificativas preservadas.":"Alterações salvas.",id,after);});
    }
    private void justify(ClassAttendanceService.RosterRow row){
        var d=draftFor(row);var controller=new AttendanceJustificationController(row.student().fullName()+" (#"+row.student().id()+")",selection.getText(),d.reason);
        var content=FxmlViews.<DialogPane>load("/fxml/attendance-justification.fxml",controller);
        var dialog=new Dialog<String>();dialog.initOwner(root.getScene().getWindow());dialog.setTitle("Justificar frequência");dialog.setDialogPane(content);dialog.getDialogPane().setId("attendance-justification");
        var apply=controller.apply();
        dialog.getDialogPane().lookupButton(apply).addEventFilter(javafx.event.ActionEvent.ACTION,e->{if(controller.text().isBlank() || controller.text().length()>2000){controller.error();e.consume();}});
        dialog.setResultConverter(button->button==apply?controller.text():null);dialog.showAndWait().ifPresent(text->{d.reason=text;roster.refresh();message.setText("Justificativa em edição. Use Salvar alterações para confirmar.");});
    }
    @FXML private void searchHistory() {
        var f=filter();var student=historySearch.getSelectedItem();
        if(!historyPupil.getEditor().getText().isBlank() && student==null){error("Escolha um aluno nas sugestões ou apague a pesquisa para consultar todos.");return;}
        var query=new ClassAttendanceService.HistoryFilter(f.from(),f.to(),f.classId(),f.teacherId(),student==null?null:student.id(),f.status(),historyStatus.getValue(),historySource.getValue());
        run(() -> attendance.history(query),r -> {history.getItems().setAll(r.rows());var i=r.indicators();indicators.setText("Aulas concluídas: "+i.completedSessions()+" | Presenças: "+i.present()+" | Ausências: "+i.absent()+" | Pendentes sem decisão: "+i.pending()+" | Frequência: "+i.percentage()+". Denominador: "+i.denominator()+" registros explícitos em aulas concluídas; canceladas e futuras excluídas.");message.setText("Histórico atualizado: "+r.rows().size()+" lançamento(s).");});
    }
    private void changed(String notice,long id) {load(notice,id);message.setText(notice);}
    private void conflicts(Function<Set<Long>,TrainingSession> work,Set<Long> approved) {conflicts(work,approved,()->{});}
    private void conflicts(Function<Set<Long>,TrainingSession> work,Set<Long> approved,Runnable after) {
        saving=true;AsyncAction.run(root,message,() -> work.apply(approved),l -> {saving=false;if(current()){clearDraft();from.setValue(l.date());to.setValue(l.date());openAfterLoad=l.id();load("Aula salva com sucesso.",l.id(),after);}},failure -> {
            saving=false;if(!current())return;
            if(failure instanceof TrainingSessionService.Conflict conflict){String details=String.join("\n",conflict.descriptions());
                if(confirm("Conflito entre aulas",details+"\nDeseja prosseguir mesmo assim?")){var accepted=new HashSet<>(approved);conflict.sessions().forEach(s -> accepted.add(s.id()));conflicts(work,Set.copyOf(accepted),after);}}
            else error(UserFeedback.description(failure));
        });
    }
    private boolean requireSelection(){if(selected!=null)return true;error("Selecione uma aula na tabela.");return false;}
    private void updateButtons(){var state=selected==null?null:selected.session().status();boolean scheduled=state==TrainingSession.Status.SCHEDULED,running=state==TrainingSession.Status.IN_PROGRESS;
        classChoice.setDisable(selected!=null);scheduleTeacherField.setVisible(selected==null);scheduleTeacherField.setManaged(selected==null);
        reschedule.setDisable(!scheduled);cancel.setDisable(!scheduled);startLesson.setDisable(!scheduled || !auth.can(RUN_SESSIONS));closeLesson.setDisable(!running || !auth.can(RUN_SESSIONS));
        saveChanges.setDisable(selected==null || baseline==null || (!running&&!scheduled) || !auth.can(RUN_SESSIONS));
        ministerChoice.setDisable(!running&&!scheduled || !auth.can(RUN_SESSIONS));observations.setEditable((running||scheduled)&&auth.can(RUN_SESSIONS));changes.setEditable(observations.isEditable());
    }
    private boolean current(){return !retired && auth.can(VIEW_SESSIONS) && generation==identity.generation();}
    private <T>void write(Callable<T> work,Consumer<T> success){
        saving=true;AsyncAction.run(root,message,work,value->{saving=false;if(current())success.accept(value);},failure->{saving=false;if(current())error(UserFeedback.description(failure));});
    }
    private <T>void run(Callable<T> work,Consumer<T> success){AsyncAction.run(root,message,work,value -> {if(current())success.accept(value);},failure -> {if(current())error(UserFeedback.description(failure));});}
    private void error(String text){message.setText(text);UserFeedback.error(root,text);}
    private boolean confirm(String title,String text){br.com.wadahouse.view.AppDialog alert=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,text,ButtonType.CANCEL,ButtonType.OK);alert.setTitle(title);alert.setHeaderText(title);alert.getDialogPane().setId("session-confirmation");if(root.getScene()!=null)alert.initOwner(root.getScene().getWindow());boolean ok=alert.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;if(!ok)message.setText("Operação cancelada. Nenhuma alteração realizada.");return ok;}
    private static <T>void options(ComboBox<T> combo,List<T> values,boolean all){T selected=combo.getValue();combo.getItems().clear();if(all)combo.getItems().add(null);combo.getItems().addAll(values);if(values.contains(selected))combo.setValue(selected);else combo.getSelectionModel().clearSelection();}
    private static void visible(javafx.scene.Node node,boolean value){node.setVisible(value);node.setManaged(value);}
    private static String formatDate(LocalDate date){return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").format(date);}
    private static String formatInstant(Instant instant){return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC).format(instant);}
    private static String actionLabel(String action){return switch(action){case "SYSTEM_STARTED" -> "Início automático";case "PENDING_ASSIGNED" -> "Identificação atribuída";case "GENERATED" -> "Aula gerada";case "CREATED" -> "Aula criada";case "RESCHEDULED" -> "Reagendada";case "STARTED" -> "Iniciada";case "COMPLETED" -> "Encerrada";case "CANCELLED" -> "Cancelada";case "DETAILS_UPDATED" -> "Dados da aula atualizados";case "JUSTIFIED" -> "Justificativa atualizada";case "RECORDED" -> "Frequência registrada";case "CORRECTED" -> "Correção administrativa";case "HISTORICAL_INSERT" -> "Inclusão histórica";default -> action;};}
    private static String friendlyValue(String value){return value.replace("IN_PROGRESS","Em andamento").replace("SCHEDULED","Programada").replace("COMPLETED","Encerrada").replace("CANCELLED","Cancelada").replace("PRESENT","Presente").replace("ABSENT","Ausente").replace("MANUAL","Manual").replace("BIOMETRIC","Biométrica").replace("excepcional=false","excepcional=não").replace("excepcional=true","excepcional=sim");}
    private static String interval(TrainingSession l){return l.start()+"–"+l.end();}
    private static String sessionLabel(TrainingSession.Status s){return s==null?"":switch(s){case SCHEDULED -> "Programada";case IN_PROGRESS -> "Em andamento";case COMPLETED -> "Encerrada";case CANCELLED -> "Cancelada";};}
    private static String typeLabel(TrainingSession.Type t){return t==null?"":switch(t){case REGULAR -> "Regular";case EXTRAORDINARY -> "Extraordinária";case REPLACEMENT -> "Reposição";};}
    private static String presenceLabel(ClassAttendance.Status s){return s==null?"Escolha a situação":s==ClassAttendance.Status.PRESENT?"Presente":"Ausente";}
}
