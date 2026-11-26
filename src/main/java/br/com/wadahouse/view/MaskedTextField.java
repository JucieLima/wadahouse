package br.com.wadahouse.view;

import java.util.ArrayList;
import java.util.List;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;

/**
 * Campo com máscara declarativa em FXML. Adaptado da API do MaskedTextField
 * fornecido (gbfragoso, versão 2.1), usando TextFormatter para preservar o
 * histórico de edição do JavaFX. A máscara não substitui validações de domínio.
 */
public class MaskedTextField extends TextField {
    private final StringProperty mask = new SimpleStringProperty(this, "mask", "");
    private final StringProperty plainText = new SimpleStringProperty(this, "plainText", "");
    private List<Slot> slots = List.of();
    private char placeholder = '_';
    private boolean synchronizing;

    public MaskedTextField() {
        setTextFormatter(new TextFormatter<String>(this::formatChange));
        textProperty().addListener((observable, old, value) -> updatePlainText());
        plainText.addListener((observable, old, value) -> {
            if (synchronizing) return;
            setText(value == null ? "" : value);
            updatePlainText();
        });
        mask.addListener((observable, old, value) -> {
            slots = compile(value);
            setText("");
            updatePlainText();
        });
    }

    public MaskedTextField(String mask) {
        this();
        setMask(mask);
    }

    public MaskedTextField(String mask, char placeholder) {
        this();
        setPlaceholder(placeholder);
        setMask(mask);
    }

    public String getMask() { return mask.get(); }
    public void setMask(String value) { mask.set(value == null ? "" : value); }
    public StringProperty maskProperty() { return mask; }
    public String getPlainText() { return plainText.get(); }
    public void setPlainText(String value) { plainText.set(value == null ? "" : value); }
    public StringProperty plainTextProperty() { return plainText; }
    public char getPlaceholder() { return placeholder; }

    public void setPlaceholder(char value) {
        String previous = getPlainText();
        placeholder = value;
        setText(previous);
    }

    private TextFormatter.Change formatChange(TextFormatter.Change change) {
        if (!change.isContentChange() || slots.isEmpty()) return change;
        Formatted formatted = format(change.getControlNewText(), change.getCaretPosition());
        // Rejeitar a edição inteira impede que uma colagem inválida altere parte do valor.
        if (formatted == null) return null;
        int caret = formatted.caret();
        if (change.isDeleted() && change.getText().isEmpty()
                && change.getRangeEnd() - change.getRangeStart() == 1
                && change.getRangeStart() < slots.size()
                && slots.get(change.getRangeStart()).isLiteral()) {
            caret = change.getRangeStart();
        }
        change.setRange(0, change.getControlText().length());
        change.setText(formatted.text());
        change.selectRange(Math.min(caret, formatted.text().length()), Math.min(caret, formatted.text().length()));
        return change;
    }

    private Formatted format(String input, int inputCaret) {
        inputCaret = (int) input.substring(0, Math.min(inputCaret, input.length())).chars()
                .filter(value -> value != placeholder).count();
        input = input.replace(String.valueOf(placeholder), "");
        StringBuilder output = new StringBuilder();
        int cursor = 0, caret = 0, filled = 0;
        for (Slot slot : slots) {
            if (slot.isLiteral()) {
                int beforeLiteral = cursor;
                output.append(slot.literal());
                if (cursor < input.length() && input.charAt(cursor) == slot.literal()) cursor++;
                boolean previousFilled = output.length() > 1 && output.charAt(output.length() - 2) != placeholder;
                if (beforeLiteral <= inputCaret && previousFilled) caret = output.length();
                continue;
            }
            while (cursor < input.length() && !slot.accepts(input.charAt(cursor))
                    && isLiteral(input.charAt(cursor))) cursor++;
            if (cursor == input.length()) {
                output.append(placeholder);
                continue;
            }
            char value = input.charAt(cursor);
            if (!slot.accepts(value)) return null;
            output.append(slot.convert(value));
            filled++;
            cursor++;
            if (cursor <= inputCaret) caret = output.length();
        }
        while (cursor < input.length() && isLiteral(input.charAt(cursor))) cursor++;
        if (cursor != input.length()) return null;
        // Campo vazio continua vazio: mantém promptText e campos opcionais utilizáveis.
        return filled == 0 ? new Formatted("", 0) : new Formatted(output.toString(), caret);
    }

    private boolean isLiteral(char value) {
        return slots.stream().anyMatch(slot -> slot.isLiteral() && slot.literal() == value);
    }

    private void updatePlainText() {
        if (synchronizing) return;
        String value = getText() == null ? "" : getText();
        StringBuilder plain = new StringBuilder();
        if (slots.isEmpty()) plain.append(value);
        else for (int i = 0; i < Math.min(value.length(), slots.size()); i++) {
            if (!slots.get(i).isLiteral() && value.charAt(i) != placeholder) plain.append(value.charAt(i));
        }
        synchronizing = true;
        try { if (!plainText.isBound()) plainText.set(plain.toString()); }
        finally { synchronizing = false; }
    }

    private static List<Slot> compile(String pattern) {
        List<Slot> result = new ArrayList<>();
        if (pattern == null) return result;
        for (int i = 0; i < pattern.length(); i++) {
            char value = pattern.charAt(i);
            if (value == '\'') {
                if (++i == pattern.length()) throw new IllegalArgumentException("A máscara termina com um escape incompleto.");
                result.add(new Slot('\0', pattern.charAt(i)));
            } else if ("#?HULA*".indexOf(value) >= 0) result.add(new Slot(value, '\0'));
            else result.add(new Slot('\0', value));
        }
        return List.copyOf(result);
    }

    private record Formatted(String text, int caret) { }

    private record Slot(char token, char literal) {
        boolean isLiteral() { return token == '\0'; }
        boolean accepts(char value) {
            return switch (token) {
                case '#' -> value >= '0' && value <= '9';
                case '?', 'U', 'L' -> Character.isLetter(value);
                case 'H' -> value >= '0' && value <= '9' || value >= 'a' && value <= 'f' || value >= 'A' && value <= 'F';
                case 'A' -> Character.isLetterOrDigit(value);
                case '*' -> true;
                default -> false;
            };
        }
        char convert(char value) {
            return switch (token) {
                case 'U' -> Character.toUpperCase(value);
                case 'L' -> Character.toLowerCase(value);
                default -> value;
            };
        }
    }
}
