package br.com.wadahouse.service.biometric.controlid;

import java.io.*;
import java.nio.charset.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class DiagnosticConsoleTest {
    @Test void emitsUtf8OnBothStreamsEvenWithLegacyUnderlyingEncoding() {
        PrintStream previousOut=System.out,previousErr=System.err;
        var output=new ByteArrayOutputStream();var error=new ByteArrayOutputStream();
        String message="Diagnóstico — comparação, código, operação, extração: VÁLIDA";
        try {
            System.setOut(new PrintStream(output,true,Charset.forName("windows-1252")));
            System.setErr(new PrintStream(error,true,Charset.forName("windows-1252")));
            DiagnosticConsole.configureUtf8();System.out.print(message);System.err.print(message);
            System.out.flush();System.err.flush();
            assertThat(output.toByteArray()).isEqualTo(message.getBytes(StandardCharsets.UTF_8));
            assertThat(error.toString(StandardCharsets.UTF_8)).isEqualTo(message);
        } finally { System.setOut(previousOut);System.setErr(previousErr); }
    }
}
