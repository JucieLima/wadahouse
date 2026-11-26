package br.com.wadahouse.controller;

import br.com.wadahouse.model.DashboardData.RecentActivity;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

public final class DashboardActivityController {
    private final RecentActivity value;
    private final ZoneId zone;
    @FXML private Label title,detail,when;
    public DashboardActivityController(RecentActivity value,ZoneId zone){this.value=value;this.zone=zone;}
    @FXML private void initialize(){
        title.setText(switch(value.action()){
            case "CREATED"->"Aula cadastrada";case "GENERATED"->"Aula gerada pela programação";case "RESCHEDULED"->"Aula reagendada";
            case "CANCELLED"->"Aula cancelada";case "STARTED"->"Aula iniciada";case "COMPLETED"->"Aula encerrada";
            case "RECORDED"->"Frequência registrada";case "CORRECTED"->"Frequência corrigida";case "HISTORICAL_INSERT"->"Frequência histórica registrada";
            default->value.attendance()?"Registro de frequência atualizado":"Registro de aula atualizado";
        });
        detail.setText(value.className()+" • Aula #"+value.sessionId());when.setText(DateTimeFormatter.ofPattern("dd/MM 'às' HH:mm").withZone(zone).format(value.at()));
    }
}
