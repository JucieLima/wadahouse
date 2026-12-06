package br.com.wadahouse;

import javafx.application.Application;

/** Ponto de entrada separado de Application para executar também via java -jar. */
public final class Launcher {
    private Launcher() {
    }

    public static void main(String[] args) {
        if (args.length == 1 && "--hash-password".equals(args[0])) {
            var console = System.console();
            if (console == null) throw new IllegalStateException("Execute em um terminal interativo para digitar a senha sem exibição.");
            char[] secret = console.readPassword("Senha inicial (12 caracteres, maiúscula, minúscula, número e especial): ");
            if (secret == null) return;
            try {
                new br.com.wadahouse.service.PasswordService().validateNew(new String(secret));
                console.printf("%s%n", new br.com.wadahouse.service.PasswordService().hash(new String(secret)));
            } finally {
                java.util.Arrays.fill(secret, '\0');
            }
            return;
        }
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("pt-BR"));
        Application.launch(WadaHouseApplication.class, args);
    }
}
