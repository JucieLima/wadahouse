package br.com.wadahouse;

import br.com.wadahouse.view.AutoCompleteComboBox;
import java.util.List;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.autocompleteUiTest",matches="true")
class AutoCompleteComboBoxUiTest {
    private record Candidate(long id,String name) { }
    private Stage stage;

    @Test void filtersNamesAndKeepsOnlyExplicitSelectionsFromReloadedSource() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(() -> {Platform.setImplicitExit(false);ready.complete(null);});ready.get(10,TimeUnit.SECONDS);
        try {
            fx(() -> {
                var ana=new Candidate(1,"Ana Souza");var sameName=new Candidate(2,"Ana Souza");var alvaro=new Candidate(3,"Álvaro Silva");
                var loaded=FXCollections.observableArrayList(ana,sameName,alvaro);
                ComboBox<Candidate> combo=new ComboBox<>(loaded);combo.setPromptText("Selecione o aluno");
                combo.setConverter(new StringConverter<>() {
                    public String toString(Candidate c){return c==null?"":c.name()+" (#"+c.id()+")";}
                    public Candidate fromString(String text){return null;}
                });
                var helper=new AutoCompleteComboBox<>(combo,Candidate::name);
                Button other=new Button("Outro campo");stage=new Stage();stage.setScene(new Scene(new VBox(12,combo,other),450,200));stage.show();
                assertThat(combo.isEditable()).isTrue();assertThat(combo.getItems()).hasSize(3);
                var editor=combo.getEditor();
                editor.setText("ALV");assertThat(combo.getItems()).containsExactly(alvaro);assertThat(helper.getSelectedItem()).isNull();
                editor.selectAll();editor.replaceSelection("ANA");assertThat(combo.getItems()).containsExactly(ana,sameName);
                key(combo,KeyCode.ENTER);assertThat(helper.getSelectedItem()).isNull(); // Duplicate names require a real choice.
                editor.setText("zzz");assertThat(combo.getItems()).isEmpty();
                editor.clear();assertThat(combo.getItems()).hasSize(3);assertThat(loaded).hasSize(3);
                editor.setText("ana");editor.positionCaret(3);editor.deletePreviousChar();
                assertThat(editor.getText()).isEqualTo("an");assertThat(combo.getItems()).hasSize(2);
                combo.getSelectionModel().select(sameName);helper.setItem();
                assertThat(helper.getSelectedItem()).isEqualTo(sameName);assertThat(editor.getText()).isEqualTo("Ana Souza (#2)");
                editor.appendText("x");assertThat(helper.getSelectedItem()).isNull();
                editor.setText("alv");key(combo,KeyCode.ENTER);
                assertThat(helper.getSelectedItem()).isEqualTo(alvaro);assertThat(combo.getValue()).isEqualTo(alvaro);
                assertThat(editor.getText()).isEqualTo("Álvaro Silva (#3)");
                other.requestFocus();assertThat(combo.getConverter().fromString(editor.getText())).isEqualTo(alvaro);
                assertThat(combo.getConverter().fromString("Pessoa inexistente")).isNull();
                helper.setItems(loaded);assertThat(helper.getSelectedItem()).isEqualTo(alvaro);
                var bruna=new Candidate(4,"Bruna Lima");helper.setItems(List.of(ana,sameName,bruna));
                assertThat(helper.getSelectedItem()).isNull();assertThat(combo.getValue()).isNull();
                editor.setText("bru");assertThat(combo.getItems()).containsExactly(bruna);
                editor.clear();assertThat(combo.getItems()).containsExactly(ana,sameName,bruna);
                key(combo,KeyCode.DOWN);assertThat(combo.isShowing()).isTrue();
                key(combo,KeyCode.ESCAPE);assertThat(combo.isShowing()).isFalse();
                editor.setText("Bruna Lima (#4)");assertThat(helper.getSelectedItem()).isNull();
                return null;
            });
            fx(() -> {combo().getEditor().requestFocus();return null;});
            fx(() -> {combo().getEditor().setText("bru");return null;});
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(!fx(() -> combo().isShowing())) {
                if(System.nanoTime()>deadline)throw new AssertionError("Sugestões não abriram durante a digitação.");
                Thread.sleep(20);
            }
            fx(() -> {
                assertThat(combo().getItems()).containsExactly(new Candidate(4,"Bruna Lima"));
                key(combo(),KeyCode.DOWN);key(combo(),KeyCode.ENTER);
                assertThat(combo().getValue()).isEqualTo(new Candidate(4,"Bruna Lima"));
                assertThat(combo().isShowing()).isFalse();return null;
            });
        } finally {fx(() -> {if(stage!=null)stage.close();return null;});Platform.exit();}
    }
    @SuppressWarnings("unchecked")
    private ComboBox<Candidate> combo(){return (ComboBox<Candidate>)((VBox)stage.getScene().getRoot()).getChildren().getFirst();}
    private static void key(ComboBox<?> combo,KeyCode code){Event.fireEvent(combo,new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,false,false,false,false));}
    private <T>T fx(Callable<T> action) throws Exception {var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
}
