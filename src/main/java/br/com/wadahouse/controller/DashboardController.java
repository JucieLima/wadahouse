package br.com.wadahouse.controller;

import br.com.wadahouse.model.*;
import br.com.wadahouse.model.DashboardData.*;
import br.com.wadahouse.service.DashboardService;
import br.com.wadahouse.view.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;
import static br.com.wadahouse.model.Permission.*;

public final class DashboardController {
    private final DashboardService service;
    private final Consumer<NavigationPage> navigate;
    private final Runnable settings;
    private Runnable enrollAction;
    @FXML private Button enroll;
    @FXML private HBox warningBox;
    private Set<String> currentWarnings=Set.of();
    private final Set<String> dismissedWarnings=new HashSet<>();
    @FXML private Tooltip refreshTooltip,studentsDetail,classesDetail,sessionsDetail,attendanceDetail;
    @FXML private Node refreshIcon,refreshProgress;
    @FXML private ToggleGroup periodGroup;
    @FXML private Label warningText;
    private final long stamp;
    private boolean busy,disposed,filling;
    private DashboardData snapshot;
    @FXML private VBox root,data,errorBox,leftColumn,rightColumn,chartCard,beltCard,agendaCard,pendingCard,activityCard,beltRows,activityRows;
    @FXML private VBox studentCard,classCard,sessionCard,attendanceCard;
    @FXML private GridPane shortcuts,kpis,body;
    @FXML private HBox loading,period,header,headerActions;
    @FXML private Button refresh,studentsShortcut,classesShortcut,sessionsShortcut,settingsShortcut;
    @FXML private Label studentsCaption,institution,greeting,updated,errorText,studentsValue,classesValue,sessionsValue,attendanceValue;
    @FXML private Label chartTitle,chartSummary,coverage,chartEmpty,beltTitle,beltSummary,beltEmpty,agendaDate,agendaEmpty,activityEmpty;
    @FXML private AreaChart<Number,Number> chart;
    @FXML private NumberAxis dateAxis,countAxis;
    @FXML private ListView<AgendaItem> agenda;
    private final DateTimeFormatter shortDate=DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public DashboardController(DashboardService service,Consumer<NavigationPage> navigate,Runnable settings){
        this.service=service;this.navigate=navigate;this.settings=settings;stamp=service.sessionStamp();
    }
    @FXML private void initialize(){
        warningBox.managedProperty().bind(warningBox.visibleProperty());
        periodGroup.selectedToggleProperty().addListener((o,old,selected)->{
            if(filling)return;
            if(selected==null||busy){filling=true;periodGroup.selectToggle(old);filling=false;return;}
            refresh();
        });
        for(var card:List.of(studentCard,classCard,sessionCard,attendanceCard)){
            var link=(Button)card.lookup(".dashboard-kpi-link");
            ((Region)link.getGraphic()).prefWidthProperty().bind(link.widthProperty().subtract(2));
        }
        root.widthProperty().addListener((o,a,b)->reflow());
        dateAxis.setTickLabelFormatter(new StringConverter<>(){
            public String toString(Number value){return LocalDate.ofEpochDay(value.longValue()).format(DateTimeFormatter.ofPattern("dd/MM"));}
            public Number fromString(String text){throw new UnsupportedOperationException();}
        });
        countAxis.setTickLabelFormatter(new StringConverter<>(){
            public String toString(Number value){return Long.toString(value.longValue());}
            public Number fromString(String text){throw new UnsupportedOperationException();}
        });
        agenda.setCellFactory(list->new ListCell<>(){
            @Override protected void updateItem(AgendaItem item,boolean empty){
                super.updateItem(item,empty);setText(null);
                if(empty||item==null){setGraphic(null);return;}
                VBox row=FxmlViews.load("/fxml/components/dashboard-agenda-row.fxml",new DashboardAgendaController(item,()->go(NavigationPage.SESSIONS)));
                row.prefWidthProperty().bind(list.widthProperty().subtract(38));row.maxWidthProperty().bind(row.prefWidthProperty());setGraphic(row);
            }
        });
        visible(pendingCard,false);refresh();
    }
    private void visible(Node node,boolean value){node.setVisible(value);if(!node.managedProperty().isBound())node.setManaged(value);}
    private boolean valid(){
        if(disposed)return false;
        if(service.isCurrent(stamp))return true;
        visible(data,false);visible(loading,false);visible(errorBox,true);refresh.setDisable(true);period.setDisable(true);
        institution.setText("Dashboard indisponível");greeting.setText("");updated.setText("");visible(warningBox,false);refreshVisual(false);refresh.setDisable(true);
        errorText.setText("Sua sessão foi encerrada ou substituída. Entre novamente para consultar o painel.");return false;
    }
    @FXML private void refresh(){
        if(busy||!valid())return;
        int days=Integer.parseInt(periodGroup.getSelectedToggle().getUserData().toString());busy=true;refreshVisual(true);refresh.setDisable(true);period.setDisable(true);visible(data,false);visible(errorBox,false);visible(loading,true);
        if(snapshot==null)institution.setText("Carregando painel…");
        AsyncAction.run(refresh,updated,()->service.load(stamp,days),loaded->{
            if(!valid())return;busy=false;refreshVisual(false);period.setDisable(false);visible(loading,false);snapshot=loaded;render(loaded);visible(data,true);
        },failure->{
            if(!valid())return;busy=false;refreshVisual(false);period.setDisable(false);visible(loading,false);visible(data,false);visible(errorBox,true);
            if(snapshot==null)institution.setText("Dashboard indisponível");
            String text=failure instanceof org.springframework.dao.DataAccessException?"Não foi possível carregar os indicadores. Seus dados foram preservados. Tente atualizar novamente.":UserFeedback.description(failure);
            errorText.setText(text);updated.setText("Indicadores indisponíveis.");UserFeedback.error(root,text);
        });
    }
    private void render(DashboardData d){
        institution.setText("Visão Geral da Academia - "+d.institution());greeting.setText("Olá, "+d.userName()+". Confira os dados registrados da academia."+(d.personal()?" Seu cadastro vinculado • acesso pessoal":d.can(MANAGE_ACADEMY_SETTINGS)?"":" Aulas e turmas em que você atua."));
        updated.setText("Atualizado às "+DateTimeFormatter.ofPattern("HH:mm").withZone(d.zone()).format(d.loadedAt())+" • "+d.zone().getId());
        refreshTooltip.setText("Atualizar indicadores\n"+updated.getText());
        visible(enroll,d.can(WRITE_STUDENTS));visible(studentsShortcut,d.can(READ_STUDENTS));visible(classesShortcut,d.can(VIEW_CLASSES));visible(sessionsShortcut,d.can(VIEW_SESSIONS));visible(settingsShortcut,d.can(MANAGE_ACADEMY_SETTINGS));
        visible(studentCard,d.activeStudents()!=null);visible(classCard,d.activeClasses()!=null);visible(sessionCard,d.can(VIEW_SESSIONS));visible(attendanceCard,d.presences()!=null);
        studentsCaption.setText(d.personal()?"SEU CADASTRO ATIVO":"ALUNOS ATIVOS");studentsValue.setText(number(d.activeStudents()));studentsDetail.setText(d.personal()?"Somente seu cadastro de aluno vinculado.":"Cadastros de alunos com situação ativa.");studentsValue.setAccessibleHelp(studentsDetail.getText());
        classesValue.setText(number(d.activeClasses()));classesDetail.setText(number(d.activeSchedules())+" horário(s) recorrente(s) ativo(s)"+(d.can(MANAGE_ACADEMY_SETTINGS)?".":" nas suas turmas."));
        sessionsValue.setText(Integer.toString(d.agenda().size()));
        var statusCounts=new ArrayList<String>();for(var state:TrainingSession.Status.values()){
            long count=d.agenda().stream().filter(a->a.status()==state).count();
            if(count>0)statusCounts.add(count+" "+status(state).toLowerCase(Locale.forLanguageTag("pt-BR"))+(count>1&&state!=TrainingSession.Status.IN_PROGRESS?"s":""));
        }
        sessionsDetail.setText(statusCounts.isEmpty()?"Nenhuma aula concreta cadastrada para hoje.":String.join(" • ",statusCounts));
        attendanceValue.setText(number(d.presences()));attendanceDetail.setText("Presenças aluno/aula nos últimos "+d.days()+" dias.");
        visible(chartCard,d.can(VIEW_ATTENDANCE_HISTORY));visible(agendaCard,d.can(VIEW_SESSIONS));visible(activityCard,d.can(VIEW_ATTENDANCE_HISTORY));
        visible(beltCard,d.can(READ_STUDENTS));visible(rightColumn,d.can(VIEW_SESSIONS)||d.can(VIEW_ATTENDANCE_HISTORY));
        if(d.can(VIEW_ATTENDANCE_HISTORY))renderChart(d);
        beltTitle.setText(d.personal()?"Graduação do seu cadastro":"Distribuição dos alunos por faixa");
        beltSummary.setText(number(d.activeStudents())+(d.personal()?" cadastro(s) ativo(s) vinculado(s) à sua conta.":" aluno(s) ativo(s), contado(s) uma única vez por cadastro."));
        beltRows.getChildren().setAll(d.belts().stream().map(b->(Node)FxmlViews.load("/fxml/components/dashboard-belt-row.fxml",new DashboardBeltController(b))).toList());
        visible(beltEmpty,d.belts().isEmpty());
        agendaDate.setText(d.today().format(shortDate));agenda.getItems().setAll(d.agenda());visible(agenda,!d.agenda().isEmpty());visible(agendaEmpty,d.agenda().isEmpty());
        agenda.setPrefHeight(Math.min(460,d.agenda().size()*182+8));
        activityRows.getChildren().setAll(d.activities().stream().map(a->(Node)FxmlViews.load("/fxml/components/dashboard-activity-row.fxml",new DashboardActivityController(a,d.zone()))).toList());
        visible(activityEmpty,d.activities().isEmpty());reflow();
    }
    private void renderChart(DashboardData d){
        chartTitle.setText("Evolução das presenças • "+d.days()+" dias");chartSummary.setText(number(d.presences())+" presença(s) registrada(s) de "+d.from().format(shortDate)+" a "+d.today().format(shortDate)+".");
        coverage.setText("Por data da aula. Histórico de programação conhecido desde "+d.knownSince().format(shortDate)+"; antes do marco, somente registros explícitos. Zero significa sem presença registrada, não ausência.");
        chart.getData().clear();XYChart.Series<Number,Number> segment=null;long max=0;
        for(var day:d.daily()){
            if(day.count()==null){segment=null;continue;}
            if(segment==null){segment=new XYChart.Series<>();segment.setName("Presenças aluno/aula");chart.getData().add(segment);}
            segment.getData().add(new XYChart.Data<>(day.date().toEpochDay(),day.count()));max=Math.max(max,day.count());
        }
        dateAxis.setLowerBound(d.from().toEpochDay());dateAxis.setUpperBound(d.today().toEpochDay());dateAxis.setTickUnit(d.days()==7?1:d.days()==30?5:15);
        countAxis.setLowerBound(0);countAxis.setTickUnit(Math.max(1,Math.ceil(max/4.0)));countAxis.setUpperBound(Math.max(4,Math.ceil(max/countAxis.getTickUnit())*countAxis.getTickUnit()));
        chart.setAccessibleText(chartSummary.getText()+" "+coverage.getText());visible(chart,d.presences()>0);visible(chartEmpty,d.presences()==0);
    }
    private String number(Long number){return number==null?"—":Long.toString(number);}
    private void reflow(){
        double width=root.getWidth();int columns=width>=820?4:width>=540?2:1;
        grid(shortcuts,columns);grid(kpis,columns);
        boolean two=width>=820&&rightColumn.isManaged();
        body.getColumnConstraints().get(0).setPercentWidth(two?65:100);body.getColumnConstraints().get(1).setPercentWidth(two?35:0);
        GridPane.setColumnIndex(rightColumn,two?1:0);GridPane.setRowIndex(rightColumn,two?0:1);
    }
    private void grid(GridPane grid,int columns){
        var children=grid.getChildren().stream().filter(Node::isManaged).toList();columns=Math.min(columns,Math.max(1,children.size()));
        for(int i=0;i<grid.getColumnConstraints().size();i++)grid.getColumnConstraints().get(i).setPercentWidth(i<columns?100.0/columns:0);
        for(int i=0;i<children.size();i++){GridPane.setColumnIndex(children.get(i),i%columns);GridPane.setRowIndex(children.get(i),i/columns);}
    }
    @FXML private void openStudents(){go(NavigationPage.STUDENTS);}
    @FXML private void openClasses(){go(NavigationPage.CLASSES);}
    @FXML private void openSessions(){go(NavigationPage.SESSIONS);}
    @FXML private void openSettings(){if(!valid()||snapshot==null||!snapshot.can(MANAGE_ACADEMY_SETTINGS))return;try{settings.run();}catch(RuntimeException ex){UserFeedback.error(root,UserFeedback.description(ex));}}
    private void go(NavigationPage page){
        if(!valid()||snapshot==null||busy)return;
        Permission permission=switch(page){case STUDENTS->READ_STUDENTS;case CLASSES->VIEW_CLASSES;case SESSIONS->VIEW_SESSIONS;default->VIEW_DASHBOARD;};
        if(!snapshot.can(permission))return;
        try{navigate.accept(page);}catch(RuntimeException ex){UserFeedback.error(root,UserFeedback.description(ex));}
    }
    public void setEnrollAction(Runnable action){enrollAction=action;}
    @FXML private void enrollStudent(){if(valid()&&snapshot!=null&&snapshot.can(WRITE_STUDENTS)&&enrollAction!=null)enrollAction.run();}
    public void updateOperations(br.com.wadahouse.service.OperationalDashboardService.Data operations){
        if(disposed)return;
        boolean hasNotices=!operations.notices().isEmpty(),hasPending=!operations.pending().isEmpty();
        var occurrences=new HashSet<String>();
        operations.notices().forEach(n->occurrences.add("notice:"+n.key()+":"+n.sessionId()+":"+n.message()));
        operations.pending().forEach(p->occurrences.add("pending:"+p.id()));
        presentWarnings(occurrences);
        warningText.setText(operations.notices().size()+" aviso(s) operacional(is) • "+operations.pending().size()+" identificação(ões) aguardando atribuição. Confira as pendências abaixo.");
        visible(pendingCard,hasNotices||hasPending);
    }
    public void operationsUnavailable(){if(disposed)return;visible(pendingCard,true);presentWarnings(Set.of("operations-unavailable"));warningText.setText("Não foi possível consultar os avisos operacionais. Atualize as pendências para tentar novamente.");}
    private void presentWarnings(Set<String> occurrences){
        currentWarnings=Set.copyOf(occurrences);dismissedWarnings.retainAll(currentWarnings);
        visible(warningBox,currentWarnings.stream().anyMatch(key->!dismissedWarnings.contains(key)));
    }
    @FXML private void dismissWarning(){dismissedWarnings.addAll(currentWarnings);visible(warningBox,false);}
    private void refreshVisual(boolean loading){visible(refreshIcon,!loading);visible(refreshProgress,loading);refresh.setAccessibleText(loading?"Atualizando indicadores":"Atualizar indicadores");}
    public void installOperations(Node node){pendingCard.getChildren().setAll(node);}
    public void dispose(){disposed=true;chart.getData().clear();}
    static String status(TrainingSession.Status value){return switch(value){case SCHEDULED->"Programada";case IN_PROGRESS->"Em andamento";case COMPLETED->"Encerrada";case CANCELLED->"Cancelada";};}
    static String type(TrainingSession.Type value){return switch(value){case REGULAR->"Regular";case EXTRAORDINARY->"Extraordinária";case REPLACEMENT->"Reposição";};}
}
