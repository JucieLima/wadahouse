package br.com.wadahouse.view;

import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableColumn;
import javafx.util.StringConverter;

/** Data formatting only: the columns, widths, labels and controls are declared in FXML. */
public final class ViewBindings {
    private ViewBindings() { }
    public static <T> void column(TableColumn<T,String> column,Function<T,String> text) {
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(text.apply(row.getValue())));
    }
    public static <T> void combo(ComboBox<T> combo,Function<T,String> text) {
        combo.setConverter(new StringConverter<>() {
            @Override public String toString(T item){return text.apply(item);}
            @Override public T fromString(String text){return null;}
        });
    }
}
