package br.com.wadahouse;

import br.com.wadahouse.view.MaskedTextField;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named = "wadahouse.masksUiTest", matches = "true")
class MaskedTextFieldUiTest {
    @Test void declarativeMaskSupportsEditingPropertiesAndOtherMaskTokens() throws Exception {
        var ready = new CompletableFuture<Void>();
        Platform.startup(() -> { Platform.setImplicitExit(false); ready.complete(null); });
        ready.get(10, TimeUnit.SECONDS);
        var action = new FutureTask<Void>(() -> {
            String fxml = """
                    <?import br.com.wadahouse.view.MaskedTextField?>
                    <MaskedTextField xmlns:fx="http://javafx.com/fxml/1" mask="##:##" promptText="HH:mm" />
                    """;
            MaskedTextField field = new FXMLLoader().load(new ByteArrayInputStream(fxml.getBytes(StandardCharsets.UTF_8)));
            Stage stage = new Stage();
            stage.setScene(new Scene(field, 300, 80));
            stage.show();
            try {
                assertThat(field.getMask()).isEqualTo("##:##");
                assertThat(field.getText()).isEmpty();
                field.replaceSelection("1");
                field.replaceSelection("9");
                assertThat(field.getText()).isEqualTo("19:__");
                assertThat(field.getCaretPosition()).isEqualTo(3);
                field.replaceSelection("30");
                assertThat(field.getText()).isEqualTo("19:30");
                assertThat(field.getPlainText()).isEqualTo("1930");
                field.selectAll(); field.replaceSelection("2030");
                assertThat(field.getText()).isEqualTo("20:30");
                field.undo(); assertThat(field.getText()).isEqualTo("19:30");
                assertThat(field.getPlainText()).isEqualTo("1930");
                field.redo(); assertThat(field.getText()).isEqualTo("20:30");
                field.replaceText(0, 2, "18");
                assertThat(field.getText()).isEqualTo("18:30");
                field.selectAll(); field.replaceSelection("abc");
                assertThat(field.getText()).isEqualTo("18:30");
                field.replaceSelection("12345");
                assertThat(field.getText()).isEqualTo("18:30");
                field.setPlainText("0730");
                assertThat(field.getText()).isEqualTo("07:30");
                field.setText("08:45");
                assertThat(field.getPlainText()).isEqualTo("0845");
                field.positionCaret(3); field.deletePreviousChar();
                assertThat(field.getText()).isEqualTo("08:45");
                assertThat(field.getCaretPosition()).isEqualTo(2);
                field.deletePreviousChar();
                assertThat(field.getText()).isEqualTo("04:5_");
                field.clear(); assertThat(field.getPlainText()).isEmpty();
                assertThat(field.getText()).isEmpty();

                var source = new SimpleStringProperty("0915");
                field.plainTextProperty().bindBidirectional(source);
                assertThat(field.getText()).isEqualTo("09:15");
                field.setText("10:00"); assertThat(source.get()).isEqualTo("1000");
                field.plainTextProperty().unbindBidirectional(source);
                field.clear(); field.maskProperty().set("###.###-#");
                field.setPlainText("1234567");
                assertThat(field.getText()).isEqualTo("123.456-7");
                assertThat(field.getPlainText()).isEqualTo("1234567");
                field.clear(); field.setMask("UL?A-HH'##");
                field.setPlainText("aBç4af5");
                assertThat(field.getText()).isEqualTo("Abç4-af#5");
                field.clear(); field.setMask("##:##"); field.setPlaceholder('~');
                field.setPlainText("12");
                assertThat(field.getText()).isEqualTo("12:~~");
                field.clear(); field.setMask(""); field.setText("Texto livre");
                assertThat(field.getPlainText()).isEqualTo("Texto livre");
            } finally { stage.close(); }
            return null;
        });
        try { Platform.runLater(action); action.get(20, TimeUnit.SECONDS); }
        finally { Platform.exit(); }
    }
}
