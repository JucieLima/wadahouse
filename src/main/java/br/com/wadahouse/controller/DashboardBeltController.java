package br.com.wadahouse.controller;

import br.com.wadahouse.model.DashboardData.BeltCount;
import java.util.Locale;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

public final class DashboardBeltController {
    private final BeltCount value;
    @FXML private VBox root;
    @FXML private Label name,total;
    @FXML private ProgressBar proportion;
    public DashboardBeltController(BeltCount value){this.value=value;}
    @FXML private void initialize(){
        name.setText(value.name());total.setText(value.count()+" • "+String.format(Locale.forLanguageTag("pt-BR"),"%.1f%%",value.percentage()));
        proportion.setProgress(value.percentage()/100);proportion.setAccessibleText(value.name()+": "+total.getText());
        root.getStyleClass().add("dashboard-belt-"+(value.belt()==null?"unknown":value.belt().name().toLowerCase(Locale.ROOT)));
    }
}
