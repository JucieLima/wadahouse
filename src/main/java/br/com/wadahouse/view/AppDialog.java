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
    @FXML private javafx.scene.layout.FlowPane actions;
    @FXML private javafx.scene.layout.VBox dialogContent;
    @FXML private javafx.scene.layout.HBox body;
    @FXML private ScrollPane bodyScroll;
    private double dragX,dragY;
    private boolean moving,userMoved;
    private final boolean confirmation;
    public AppDialog(Alert.AlertType type,String text,ButtonType... buttons){
        confirmation=type==Alert.AlertType.CONFIRMATION;
        var loader=new FXMLLoader(getClass().getResource("/fxml/components/app-dialog.fxml"));loader.setController(this);
        try{setDialogPane(loader.load());}catch(java.io.IOException e){throw new IllegalStateException("Não foi possível abrir o diálogo.",e);}
        initStyle(StageStyle.TRANSPARENT);setTitle("WadaHouse");setContentText(text);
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
            userMoved=false;
            pane.getScene().setFill(javafx.scene.paint.Color.TRANSPARENT);
            var clip=new javafx.scene.shape.Rectangle();clip.widthProperty().bind(pane.widthProperty());clip.heightProperty().bind(pane.heightProperty());clip.setArcWidth(16);clip.setArcHeight(16);pane.setClip(clip);
            ThemeManager.current().watch(pane.getScene());
            var safest=cancellation();
            ButtonBar bar=(ButtonBar)pane.lookup(".button-bar");
            if(bar!=null){bar.setButtonOrder(ButtonBar.BUTTON_ORDER_NONE);bar.getButtons().clear();bar.setVisible(false);bar.setManaged(false);bar.setMinHeight(0);bar.setPrefHeight(0);bar.setMaxHeight(0);bar.setStyle("-fx-padding: 0;");}
            actions.getChildren().clear();
            for(var b:pane.getButtonTypes()){
                var button=(Button)pane.lookupButton(b);boolean safe=b.getButtonData().isCancelButton();
                if(confirmation&&getHeaderText()!=null&&getHeaderText().toLowerCase(java.util.Locale.ROOT).contains("cancelar")){if(b==ButtonType.CANCEL)button.setText("Continuar edição");if(b==ButtonType.OK||b==ButtonType.YES)button.setText("Sim, cancelar");}
                button.setDefaultButton(confirmation?b==safest:b==pane.getButtonTypes().getLast());
                button.getStyleClass().add(safe?"neutral-button":"primary-button");
                ButtonBar.setButtonUniformSize(button,false);button.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);button.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
                actions.getChildren().add(button);
            }
            pane.applyCss();pane.layout();
        });
        setOnShown(e->{
            // Dialog.show() can still size its window after WINDOW_SHOWN.
            javafx.application.Platform.runLater(()->{if(isShowing()){fitHeight();if(!userMoved)WindowPlacement.center(pane.getScene().getWindow(),getOwner());}});
        });
        pane.widthProperty().addListener((o,a,b)->{if(isShowing())javafx.application.Platform.runLater(()->{if(isShowing())fitHeight();});});
    }
    public AppDialog(Alert.AlertType type){this(type,"",ButtonType.OK);}
    private void fitHeight(){
        pane.applyCss();
        var window=pane.getScene().getWindow();var reference=getOwner()==null?window:getOwner();
        var screens=javafx.stage.Screen.getScreensForRectangle(reference.getX()+reference.getWidth()/2,reference.getY()+reference.getHeight()/2,1,1);
        var bounds=(screens.isEmpty()?javafx.stage.Screen.getPrimary():screens.getFirst()).getVisualBounds();
        double width=Math.min(window.getWidth(),bounds.getWidth()-24);
        double bodyWidth=width-pane.getInsets().getLeft()-pane.getInsets().getRight()-dialogContent.getInsets().getLeft()-dialogContent.getInsets().getRight()-bodyScroll.getInsets().getLeft()-bodyScroll.getInsets().getRight();
        body.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        double natural=Math.ceil(body.prefHeight(bodyWidth)+bodyScroll.getInsets().getTop()+bodyScroll.getInsets().getBottom());
        bodyScroll.setPrefHeight(natural);bodyScroll.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        double chrome=pane.prefHeight(width)-natural;
        bodyScroll.setPrefHeight(Math.max(0,Math.min(natural,bounds.getHeight()-24-chrome)));
        double height=Math.ceil(pane.prefHeight(width));
        if(window instanceof javafx.stage.Stage stage)stage.setMinHeight(Math.min(stage.getMinHeight(),height));
        window.setHeight(height);pane.layout();
    }
    @FXML private void beginMove(javafx.scene.input.MouseEvent event){
        moving=event.getButton()==javafx.scene.input.MouseButton.PRIMARY;
        for(javafx.scene.Node node=event.getTarget() instanceof javafx.scene.Node n?n:null;node!=null;node=node.getParent())if(node instanceof ButtonBase){moving=false;break;}
        if(moving){var window=pane.getScene().getWindow();dragX=event.getScreenX()-window.getX();dragY=event.getScreenY()-window.getY();}
    }
    @FXML private void move(javafx.scene.input.MouseEvent event){if(moving&&event.isPrimaryButtonDown()){userMoved=true;var window=pane.getScene().getWindow();window.setX(event.getScreenX()-dragX);window.setY(event.getScreenY()-dragY);event.consume();}}
    private ButtonType cancellation(){return pane.getButtonTypes().stream().filter(b->b.getButtonData()==ButtonBar.ButtonData.CANCEL_CLOSE).findFirst().orElseGet(()->pane.getButtonTypes().stream().filter(b->b.getButtonData().isCancelButton()).findFirst().orElse(ButtonType.CANCEL));}
    @FXML private void dismiss(){setResult(cancellation());close();}
}
