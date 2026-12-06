package br.com.wadahouse.view;

import javafx.fxml.*;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.input.*;
import javafx.stage.FileChooser;


/** Shared one-time presentation. No credential is exposed by toString or retained after closing. */
public final class RecoveryCodePane extends VBox {
    @FXML private TextField code;
    @FXML private CheckBox stored;
    @FXML private Label result,heading,warning;
    @FXML private Button copyButton,saveButton,printButton;
    private java.time.ZoneId zone=java.time.ZoneId.of("America/Fortaleza");
    public void setZone(java.time.ZoneId zone){this.zone=java.util.Objects.requireNonNull(zone);}
    private String account="",academy="WadaHouse";
    public javafx.beans.property.BooleanProperty confirmedProperty(){return stored.selectedProperty();}
    public void setAcademy(String name){academy=name==null||name.isBlank()?"WadaHouse":name;}
    @FXML private void initialize(){result.visibleProperty().bind(result.textProperty().isNotEmpty());result.managedProperty().bind(result.visibleProperty());heading.setGraphic(Icons.of("mdi-shield-check-outline"));warning.setGraphic(Icons.of("mdi-alert-outline"));copyButton.setGraphic(Icons.of("mdi-content-copy"));saveButton.setGraphic(Icons.of("mdi-content-save-outline"));printButton.setGraphic(Icons.of("mdi-printer-outline"));}
    public RecoveryCodePane(){
        FXMLLoader loader=new FXMLLoader(getClass().getResource("/fxml/components/recovery-code.fxml"));loader.setRoot(this);loader.setController(this);
        try{loader.load();}catch(java.io.IOException e){throw new IllegalStateException("Não foi possível apresentar o código de recuperação.",e);}
        widthProperty().addListener((o,a,b)->pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("compact"),b.doubleValue()<620));
    }
    public void display(String next){clear();code.setText(next);}
    public String getAccount(){return account;}
    public void setAccount(String account){this.account=account==null?"":account;}
    public boolean confirmed(){return stored.isSelected();}
    public void clear(){code.clear();stored.setSelected(false);result.setText("");}
    @FXML private void copy(){var content=new ClipboardContent();content.putString(code.getText());Clipboard.getSystemClipboard().setContent(content);result.setText("Código copiado. Guarde-o em local seguro e limpe a área de transferência depois de armazená-lo.");}
    @FXML private void save(){
        var chooser=new FileChooser();chooser.setTitle("Guardar código de recuperação");chooser.setInitialFileName("WadaHouse-recuperacao.txt");
        var file=chooser.showSaveDialog(getScene().getWindow());if(file==null){result.setText("Salvamento cancelado. O código continua disponível nesta janela.");return;}
        String text=document();AsyncAction.run(this,result,()->{java.nio.file.Files.writeString(file.toPath(),text,java.nio.charset.StandardCharsets.UTF_8);return true;},ok->result.setText("Código salvo no arquivo escolhido. Guarde uma cópia fora deste computador."));
    }
    private String document(){return "WadaHouse — código de recuperação de uso único\nConta: "+account+"\n\n"+code.getText()+"\n\nGuarde em segurança, preferencialmente fora deste computador. Este código permite redefinir sua senha. Não compartilhe.\n";}
    private br.com.wadahouse.service.ReportService.RecoveryDocument report(){return new br.com.wadahouse.service.ReportService.RecoveryDocument(academy,account,code.getText(),java.time.Instant.now(),zone);}
    @FXML private void print(){
        var data=report();AsyncAction.run(this,result,()->new br.com.wadahouse.service.ReportService().print(data),printed->result.setText(printed?"Código enviado à impressora. Recolha e guarde o documento em segurança.":"Impressão cancelada. O código continua disponível nesta janela."));
    }
    @FXML private void exportPdf(){
        var chooser=new FileChooser();chooser.setTitle("Exportar código de recuperação em PDF");chooser.setInitialFileName("WadaHouse-recuperacao.pdf");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF","*.pdf"));
        var file=chooser.showSaveDialog(getScene().getWindow());if(file==null){result.setText("Exportação cancelada. O código continua disponível.");return;}
        var data=report();AsyncAction.run(this,result,()->{byte[] pdf=new br.com.wadahouse.service.ReportService().pdf(data);java.nio.file.Files.write(file.toPath(),pdf);return true;},ok->result.setText("PDF salvo no local escolhido. Guarde-o com segurança."));
    }
}
