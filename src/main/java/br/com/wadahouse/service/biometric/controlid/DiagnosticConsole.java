package br.com.wadahouse.service.biometric.controlid;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** Explicit encoding also works when stdout is redirected to a diagnostic report. */
final class DiagnosticConsole {
    private DiagnosticConsole() { }

    static void configureUtf8() {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
    }
}
