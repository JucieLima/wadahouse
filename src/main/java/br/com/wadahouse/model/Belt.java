package br.com.wadahouse.model;

public enum Belt {
    WHITE("Branca"), GRAY("Cinza"), YELLOW("Amarela"), ORANGE("Laranja"), GREEN("Verde"),
    BLUE("Azul"), PURPLE("Roxa"), BROWN("Marrom"), BLACK("Preta"), CORAL("Coral"), RED("Vermelha");

    private final String label;

    Belt(String label) { this.label = label; }

    @Override public String toString() { return label; }
}
