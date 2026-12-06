package br.com.wadahouse.view;

import javafx.fxml.*;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.input.*;
import javafx.stage.FileChooser;
import javafx.print.PrinterJob;

/** Shared one-time presentation. No credential is exposed by toString or retained after closing. */
public final class RecoveryCodePane extends VBox {
    @FXML private TextField code;
    @FXML private CheckBox stored;
    @FXML private Label result;
    private String account="";
    public RecoveryCodePane(){
        FXMLLoader loader=new FXMLLoader(getClass().getResource("/fxml/components/recovery-code.fxml"));loader.setRoot(this);loader.setController(this);
        try{loader.load();}catch(java.io.IOException e){throw new IllegalStateException("Não foi possível apresentar o código de recuperação.",e);}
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
    @FXML private void print(){
        PrinterJob job=PrinterJob.createPrinterJob();
        if(job==null){result.setText("Não há impressora disponível. Copie o código ou salve em arquivo.");return;}
        if(!job.showPrintDialog(getScene().getWindow())){result.setText("Impressão cancelada. O código continua disponível nesta janela.");return;}
        var label=new Label(document());label.setWrapText(true);
        AsyncAction.run(this,result,()->{if(job.printPage(label)&&job.endJob())return true;job.cancelJob();return false;},printed->
            result.setText(printed?"Código enviado à impressora. Recolha e guarde o documento em segurança.":"A impressão não foi confirmada. Salve em arquivo ou tente novamente."));
    }
}
