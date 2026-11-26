package br.com.wadahouse.view;

import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.scene.control.ComboBox;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.util.StringConverter;

/** Adaptation of the supplied autocomplete: independent source list, converter-aware labels and safe selection.
 * Must be installed once per ComboBox on the FX thread. Filtering never changes the loaded source data.
 */
public final class AutoCompleteComboBox<T> implements EventHandler<KeyEvent> {
    private final ComboBox<T> comboBox;
    private final ObservableList<T> data=FXCollections.observableArrayList();
    private final ObservableList<T> matches=FXCollections.observableArrayList();
    private final Function<T,String> searchText;
    private final StringConverter<T> converter;
    private T selectedItem;
    private boolean updating;
    private long querySequence;

    public AutoCompleteComboBox(ComboBox<T> comboBox) {
        this(comboBox,item -> comboBox.getConverter()==null?String.valueOf(item):comboBox.getConverter().toString(item));
    }

    public AutoCompleteComboBox(ComboBox<T> comboBox,Function<T,String> searchText) {
        this.comboBox=Objects.requireNonNull(comboBox);
        this.searchText=Objects.requireNonNull(searchText);
        converter=comboBox.getConverter();
        data.setAll(comboBox.getItems());
        T initial=comboBox.getValue();
        updating=true;
        comboBox.setEditable(true);
        comboBox.setConverter(new StringConverter<>() {
            @Override public String toString(T item) {return display(item);}
            // JavaFX commits editor text on Enter/focus loss. Text alone must never become a domain object.
            @Override public T fromString(String text) {
                return selectedItem!=null && data.contains(selectedItem) && Objects.equals(display(selectedItem),text)?selectedItem:null;
            }
        });
        comboBox.setItems(matches);matches.setAll(data);
        updating=false;
        comboBox.getEditor().setPromptText(comboBox.getPromptText());
        comboBox.getEditor().textProperty().addListener((observable,old,text) -> {
            if(!updating) filter(text,comboBox.getEditor().getAnchor(),comboBox.getEditor().getCaretPosition());
        });
        comboBox.valueProperty().addListener((observable,old,item) -> {
            if(updating)return;
            if(item!=null && data.contains(item)) choose(item);
            else {
                selectedItem=null;
                if(item==null)filter("",0,0);
            }
        });
        comboBox.addEventFilter(KeyEvent.KEY_PRESSED,this);
        if(initial!=null && data.contains(initial)) choose(initial);
    }

    /** Refresh from the complete loaded list, not from an already filtered view. */
    public void setItems(Collection<? extends T> items) {
        T previous=getSelectedItem();
        querySequence++;
        updating=true;
        try {
            data.setAll(items);selectedItem=null;
            comboBox.getSelectionModel().clearSelection();comboBox.setValue(null);matches.setAll(data);
            comboBox.getEditor().clear();
        } finally {updating=false;}
        if(previous!=null && data.contains(previous)) choose(previous);
    }

    public T getSelectedItem() {
        return selectedItem!=null && data.contains(selectedItem)
                && Objects.equals(display(selectedItem),comboBox.getEditor().getText())?selectedItem:null;
    }

    /** Retained from the supplied helper for explicit selection confirmation. */
    public void setItem() {
        T item=comboBox.getSelectionModel().getSelectedItem();
        if(item!=null && data.contains(item))choose(item);
        else selectedItem=null;
    }

    private void filter(String text,int anchor,int caret) {
        String query=text==null?"":text;
        long sequence=++querySequence;
        updating=true;
        try {
            selectedItem=null;
            comboBox.getSelectionModel().clearSelection();comboBox.setValue(null);
            matches.setAll(data.stream().filter(item -> normalize(searchText.apply(item)).startsWith(normalize(query))).toList());
            comboBox.getEditor().setText(query);
            comboBox.getEditor().selectRange(Math.min(anchor,query.length()),Math.min(caret,query.length()));
        } finally {updating=false;}
        if(matches.isEmpty())comboBox.hide();
        else Platform.runLater(() -> {
            if(sequence==querySequence && selectedItem==null && comboBox.getScene()!=null
                    && comboBox.getScene().getWindow()!=null && comboBox.getScene().getWindow().isShowing()
                    && (comboBox.isFocused() || comboBox.getEditor().isFocused())) comboBox.show();
        });
    }

    private void choose(T item) {
        querySequence++;
        updating=true;
        try {
            selectedItem=item;comboBox.setValue(item);
            comboBox.getEditor().setText(display(item));comboBox.getEditor().positionCaret(comboBox.getEditor().getLength());
        } finally {updating=false;}
    }

    @Override public void handle(KeyEvent event) {
        if(event.getCode()==KeyCode.ESCAPE) {querySequence++;comboBox.hide();event.consume();}
        else if(event.getCode()==KeyCode.DOWN && !comboBox.isShowing()) {
            if(!matches.isEmpty())comboBox.show();event.consume();
        } else if(event.getCode()==KeyCode.ENTER) {
            T item=comboBox.getSelectionModel().getSelectedItem();
            if(item==null && matches.size()==1)item=matches.getFirst();
            if(item!=null && matches.contains(item))choose(item);
            querySequence++;comboBox.hide();event.consume();
        }
        // Arrow navigation, caret keys and deletion keep the standard ComboBox/TextField behavior.
    }

    private String display(T item) {return item==null?"":converter==null?String.valueOf(item):converter.toString(item);}
    private static String normalize(String text) {
        return Normalizer.normalize(text==null?"":text,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
    }
}
