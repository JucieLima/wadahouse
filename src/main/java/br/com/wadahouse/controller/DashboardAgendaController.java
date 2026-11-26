package br.com.wadahouse.controller;

import br.com.wadahouse.model.DashboardData.AgendaItem;
import java.time.format.DateTimeFormatter;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

public final class DashboardAgendaController {
    private final AgendaItem value;
    private final Runnable open;
    @FXML private Label interval,name,teacher,status,presences;
    public DashboardAgendaController(AgendaItem value,Runnable open){this.value=value;this.open=open;}
    @FXML private void initialize(){
        var format=DateTimeFormatter.ofPattern("HH:mm");interval.setText(format.format(value.start())+" – "+format.format(value.end()));
        name.setText(value.className());teacher.setText(value.teacher()==null||value.teacher().isBlank()?"Professor não informado":value.teacher());
        status.setText(DashboardController.status(value.status())+" • "+DashboardController.type(value.type()));
        status.getStyleClass().add("dashboard-status-"+value.status().name().toLowerCase(java.util.Locale.ROOT));
        presences.setText(value.presences()+" presença(s) registrada(s)");
    }
    @FXML private void open(){open.run();}
}
