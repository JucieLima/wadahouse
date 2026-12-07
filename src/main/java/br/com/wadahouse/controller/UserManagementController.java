package br.com.wadahouse.controller;
import br.com.wadahouse.model.*;
import br.com.wadahouse.service.UserManagementService;
import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import static br.com.wadahouse.view.ViewBindings.column;

public final class UserManagementController {
 private final UserManagementService service;
 private final br.com.wadahouse.service.AccessRecoveryService recovery;
 @FXML private VBox root,editList,linkCard,passwordBox;
 @FXML private GridPane fields;
 @FXML private TableView<User> table;
 @FXML private TableColumn<User,String> nameColumn,usernameColumn,roleColumn,statusColumn;
 @FXML private TextField username,name;
 @FXML private ComboBox<Student> student;
 @FXML private ComboBox<Role> role;
 @FXML private CheckBox active;
 @FXML private PasswordInput password;
 @FXML private PasswordRequirements requirements;
 @FXML private Label message,formTitle,restriction,pageHeading,linkedNameHint;
 @FXML private ToggleButton newTab,editTab;
 @FXML private Button reset,saveButton;
 private AutoCompleteComboBox<Student> choices;
 private List<Student> options=List.of();
 private record Listings(List<User> users,List<Student> students){}
 private String noticeAfterRefresh;
 private User editing;
 private boolean filling,dirty,saving,disposed;
 public UserManagementController(UserManagementService service,br.com.wadahouse.service.AccessRecoveryService recovery){this.service=service;this.recovery=recovery;}
 @FXML private void initialize(){
  saveButton.setGraphic(Icons.of("mdi-content-save-outline"));for(var label:List.of(restriction,message)){label.visibleProperty().bind(label.textProperty().isNotEmpty());label.managedProperty().bind(label.visibleProperty());}
  pageHeading.setGraphic(Icons.of("mdi-account-multiple-outline"));
  root.widthProperty().addListener((o,a,b)->{boolean narrow=b.doubleValue()<650;fields.getColumnConstraints().get(0).setPercentWidth(narrow?100:50);fields.getColumnConstraints().get(1).setPercentWidth(narrow?0:50);for(int i=0;i<fields.getChildren().size();i++){var item=fields.getChildren().get(i);GridPane.setColumnIndex(item,narrow?0:i%2);GridPane.setRowIndex(item,narrow?i:i/2);}});
  root.getProperties().put(UserManagementController.class,this);
  column(nameColumn,User::name);column(usernameColumn,User::username);column(roleColumn,u->u.role().getDisplayName());column(statusColumn,u->u.active()?"Ativo":"Inativo");
  table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
  for(var editor:List.of(name,username,role,student)){if(editor.getParent() instanceof VBox box&&box.getChildren().getFirst() instanceof Label label){label.setLabelFor(editor);editor.setAccessibleText(label.getText());}}
  role.getItems().setAll(Role.ADMIN,Role.TEACHER,Role.STUDENT);role.setValue(Role.STUDENT);
  ViewBindings.combo(student,s->s==null?"":s.fullName()+" • "+(s.birthDate()==null?"nascimento não informado":BrazilianDates.date(s.birthDate()))+" • cadastro "+s.id()+(s.active()?"":" • inativo"));
  choices=new AutoCompleteComboBox<>(student,s->s.fullName());requirements.observe(password,username::getText);username.textProperty().addListener((o,a,b)->requirements.update(password.getText(),b));
  role.valueProperty().addListener((o,a,b)->{show(linkCard,b==Role.STUDENT);updateLinkedName();if(!filling)dirty=true;});
  student.valueProperty().addListener((o,a,b)->updateLinkedName());
  student.getEditor().textProperty().addListener((o,a,b)->updateLinkedName());
  for(var field:List.of(name,username,student.getEditor()))field.textProperty().addListener((o,a,b)->{if(!filling)dirty=true;});password.textProperty().addListener((o,a,b)->{if(!filling)dirty=true;});active.selectedProperty().addListener((o,a,b)->{if(!filling)dirty=true;});
  table.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(b!=null&&!filling){if(!leave()){filling=true;table.getSelectionModel().select(a);filling=false;return;}select(b);}});
  clear();refresh();
 }
 private static void show(Node n,boolean value){n.setVisible(value);n.setManaged(value);}
 private void select(User user){
  AsyncAction.run(root,message,()->user.studentId()==null?null:service.linkedStudent(user.studentId()),linked->{if(disposed)return;filling=true;editing=user;show(fields,true);saveButton.setDisable(false);show(linkCard,user.role()==Role.STUDENT);name.setText(user.name());username.setText(user.username());role.setValue(user.role());active.setSelected(user.active());password.clear();
   var available=new ArrayList<>(options);if(linked!=null){available.removeIf(s->s.id().equals(linked.id()));available.add(linked);}choices.setItems(available);student.setValue(linked);newTab.setSelected(false);editTab.setSelected(true);show(editList,true);show(passwordBox,false);reset.setDisable(false);show(reset,true);formTitle.setText("Editar conta — "+user.name()+" (@"+user.username()+")");
   restriction.setText(user.role()==Role.ADMIN?"A última conta administrativa ativa é protegida. Para alterar seu próprio papel, solicite a outro administrador autorizado.":"");filling=false;dirty=false;},failure->{if(disposed)return;filling=true;table.getSelectionModel().select(editing);filling=false;message.setText(UserFeedback.description(failure));});
 }
 private void clear(){filling=true;editing=null;show(fields,true);saveButton.setDisable(false);table.getSelectionModel().clearSelection();username.clear();password.clear();student.setValue(null);choices.setItems(options);role.setValue(Role.STUDENT);name.clear();updateLinkedName();active.setSelected(true);show(editList,false);show(passwordBox,true);show(linkCard,true);reset.setDisable(true);show(reset,false);formTitle.setText("Cadastrar usuário");restriction.setText("");message.setText("");newTab.setSelected(true);editTab.setSelected(false);filling=false;dirty=false;}
 private void updateLinkedName(){
  Student linked=role.getValue()==Role.STUDENT?choices.getSelectedItem():null;
  name.setEditable(linked==null);name.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("readonly"),linked!=null);show(linkedNameHint,linked!=null);
  if(linked!=null)name.setText(linked.fullName());
 }
 @FXML private void fresh(){if(leave())clear();}
 @FXML private void browse(){
  if(editing!=null){newTab.setSelected(false);editTab.setSelected(true);return;}
  if(!leave()){newTab.setSelected(true);editTab.setSelected(false);return;}
  clear();show(editList,true);newTab.setSelected(false);editTab.setSelected(true);show(fields,false);show(passwordBox,false);show(linkCard,false);saveButton.setDisable(true);formTitle.setText("Selecione uma conta para editar");message.setText("Selecione a conta na lista para editar.");
 }
 @FXML private void unlink(){student.setValue(null);student.getEditor().clear();dirty=true;}
 @FXML private void refresh(){if(!leave())return;AsyncAction.run(root,message,()->new Listings(service.list(),service.studentOptions()),data->{if(disposed)return;filling=true;table.getItems().setAll(data.users());options=data.students();choices.setItems(options);filling=false;if(editing!=null)table.getItems().stream().filter(u->u.id()==editing.id()).findFirst().ifPresent(this::select);if(noticeAfterRefresh!=null){message.setText(noticeAfterRefresh);noticeAfterRefresh=null;}});}
 @FXML private void resetPassword(){if(editing==null){message.setText("Selecione a conta cuja senha deseja redefinir.");return;}AccessRecoveryController.show(root.getScene().getWindow(),recovery,AccessRecoveryController.Mode.ADMIN_RESET,recovery.sessionStamp(),editing.id(),editing.name()+" (@"+editing.username()+")");}
 @FXML private void save(){
  if(editing==null&&editTab.isSelected()){message.setText("Selecione uma conta para editar ou use Nova conta para cadastrar.");return;}
  Student selected=choices.getSelectedItem();if(role.getValue()==Role.STUDENT&&selected==null&&!student.getEditor().getText().isBlank()){message.setText("Selecione um aluno da lista ou remova o texto para deixar a conta sem vínculo.");student.requestFocus();return;}
  if(editing!=null&&editing.studentId()!=null&&role.getValue()!=Role.STUDENT&&!confirm("Alterar papel e vínculo?","A conta de "+editing.name()+" deixará de estar vinculada ao cadastro de aluno. O histórico será preservado."))return;
  Long id=editing==null?null:editing.id(),studentId=role.getValue()==Role.STUDENT&&selected!=null?selected.id():null;
  String login=username.getText(),fullName=name.getText(),secret=password.getText();Role selectedRole=role.getValue();boolean enabled=active.isSelected();
  saving=true;AsyncAction.run(root,message,()->service.save(id,login,fullName,selectedRole,enabled,studentId,secret),saved->{saving=false;if(disposed)return;dirty=false;clear();noticeAfterRefresh="Conta salva com sucesso.";refresh();},failure->{saving=false;message.setText(UserFeedback.description(failure));});
 }
 private boolean confirm(String title,String text){var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,text,new ButtonType("Continuar edição",ButtonBar.ButtonData.CANCEL_CLOSE),new ButtonType("Confirmar",ButtonBar.ButtonData.OK_DONE));dialog.setHeaderText(title);if(root.getScene()!=null)dialog.initOwner(root.getScene().getWindow());return dialog.showAndWait().map(b->b.getButtonData()==ButtonBar.ButtonData.OK_DONE).orElse(false);}
 private boolean leave(){if(saving){message.setText("Aguarde a conclusão da operação antes de sair.");return false;}return !dirty||confirm("Descartar alterações?","Os campos da conta em edição serão descartados. Nenhuma alteração será salva.");}
 public static UserManagementController from(Node root){return (UserManagementController)root.getProperties().get(UserManagementController.class);}
 public void requestLeave(Runnable after){if(leave()){disposed=true;after.run();}}
}
