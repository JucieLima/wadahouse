package br.com.wadahouse.view;

import org.kordamp.ikonli.javafx.FontIcon;

public final class Icons {
    private Icons() { }

    public static FontIcon of(String literal) {
        // O pacote Material Design 2 separa os literais pela inicial do ícone.
        String name = literal.substring("mdi-".length());
        FontIcon icon = new FontIcon("mdi2" + name.charAt(0) + "-" + name);
        icon.setIconSize(20);
        return icon;
    }
}
