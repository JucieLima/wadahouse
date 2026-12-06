package br.com.wadahouse.view;

import javafx.fxml.*;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.stage.StageStyle;

/** Shared FXML dialog; close/Esc never approve a sensitive operation. */
public final class AppDialog extends Dialog<ButtonType> {
    public enum Kind { INFORMATION, SUCCESS, WARNING, ERROR, CONFIRMATION }
    public AppDialog(Kind kind,String text,ButtonType... buttons){
        this(switch(kind){case WARNING->Alert.AlertType.WARNING;case ERROR->Alert.AlertType.ERROR;case CONFIRMATION->Alert.AlertType.CONFIRMATION;default->Alert.AlertType.INFORMATION;},text,buttons);
        if(kind==Kind.SUCCESS){pane.getStyleClass().add("dialog-success");symbol.getChildren().setAll(Icons.of("mdi-check-circle-outline"));}
    }
    @FXML private DialogPane pane;
    @FXML private Label heading,message;
    @FXML private StackPane symbol;
    private final boolean confirmation;
    public AppDialog(Alert.AlertType type,String text,ButtonType... buttons){
        confirmation=type==Alert.AlertType.CONFIRMATION;
        var loader=new FXMLLoader(getClass().getResource("/fxml/components/app-dialog.fxml"));loader.setController(this);
        try{setDialogPane(loader.load());}catch(java.io.IOException e){throw new IllegalStateException("Não foi possível abrir o diálogo.",e);}
        initStyle(StageStyle.UNDECORATED);setTitle("WadaHouse");setContentText(text);
        heading.textProperty().bind(pane.headerTextProperty());message.textProperty().bind(pane.contentTextProperty());
        String semantic=switch(type){case ERROR->"error";case WARNING->"warning";case CONFIRMATION->"confirmation";default->"information";};
        pane.getStyleClass().add("dialog-"+semantic);
        symbol.getChildren().add(Icons.of(switch(type){case ERROR->"mdi-alert-circle-outline";case WARNING->"mdi-alert-outline";case CONFIRMATION->"mdi-help-circle-outline";default->"mdi-information-outline";}));
        pane.getButtonTypes().setAll(buttons.length==0?new ButtonType[]{ButtonType.OK}:buttons);
        if(confirmation&&pane.getButtonTypes().stream().noneMatch(b->b.getButtonData().isCancelButton()))pane.getButtonTypes().add(ButtonType.CANCEL);
        pane.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{if(e.getCode()==javafx.scene.input.KeyCode.ESCAPE){dismiss();e.consume();}});
        setResultConverter(b->b);setResizable(true);
        ThemeManager.install(pane);
        setOnShowing(e->{
            ThemeManager.current().watch(pane.getScene());
            var safest=pane.getButtonTypes().stream().filter(b->b.getButtonData().isCancelButton()).findFirst().orElse(null);
            if(pane.lookup(".button-bar") instanceof ButtonBar bar)bar.setButtonOrder(ButtonBar.BUTTON_ORDER_NONE);
            for(var b:pane.getButtonTypes()){
                var button=(Button)pane.lookupButton(b);boolean safe=b.getButtonData().isCancelButton();
                if(confirmation&&getHeaderText()!=null&&getHeaderText().toLowerCase(java.util.Locale.ROOT).contains("cancelar")){if(b==ButtonType.CANCEL)button.setText("Continuar edição");if(b==ButtonType.OK||b==ButtonType.YES)button.setText("Sim, cancelar");}
                button.setDefaultButton(confirmation?b==safest:b==pane.getButtonTypes().getLast());
                button.getStyleClass().add(safe?"neutral-button":"primary-button");
            }
            pane.applyCss();pane.layout();
        });
        setOnShown(e->WindowPlacement.center(pane.getScene().getWindow(),getOwner()));
    }
    public AppDialog(Alert.AlertType type){this(type,"",ButtonType.OK);}
    @FXML private void dismiss(){setResult(pane.getButtonTypes().stream().filter(b->b.getButtonData().isCancelButton()).findFirst().orElse(ButtonType.CANCEL));close();}
}
