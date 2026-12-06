package br.com.wadahouse.view;
import br.com.wadahouse.service.PasswordPolicy;
import javafx.fxml.*;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
/** Pure, inexpensive feedback, using the same policy as services. No BCrypt on key strokes. */
public final class PasswordRequirements extends VBox {
 @FXML private Label length,upper,lower,number,special,details;
 public PasswordRequirements(){var loader=new FXMLLoader(getClass().getResource("/fxml/components/password-requirements.fxml"));loader.setRoot(this);loader.setController(this);try{loader.load();}catch(java.io.IOException e){throw new IllegalStateException(e);}}
 public void observe(PasswordInput input,java.util.function.Supplier<String> username){input.textProperty().addListener((o,a,b)->update(b,username.get()));update(input.getText(),username.get());}
 public void update(String text,String username){var r=PasswordPolicy.requirements(text);state(length,r.length(),"Pelo menos 12 caracteres");state(upper,r.upper(),"Uma letra maiúscula");state(lower,r.lower(),"Uma letra minúscula");state(number,r.number(),"Um número");state(special,r.special(),"Um caractere especial");
  String problem="";if(text!=null&&!text.isEmpty()&&r.length()&&r.upper()&&r.lower()&&r.number()&&r.special())try{PasswordPolicy.validate(text,username);}catch(IllegalArgumentException e){problem=e.getMessage();}details.setText(problem);details.setManaged(!problem.isEmpty());details.setVisible(!problem.isEmpty());}
 private void state(Label label,boolean ok,String text){label.setText((ok?"✓  ":"○  ")+text);label.getStyleClass().removeAll("requirement-met","requirement-pending");label.getStyleClass().add(ok?"requirement-met":"requirement-pending");}
}
