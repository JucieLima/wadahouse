package br.com.wadahouse.model;

public enum EnrollmentStrategy {
    MANAGED("Cadastro gerenciado (recomendado)"), CONVENTIONAL("Cadastro convencional");
    private final String label;
    EnrollmentStrategy(String label){this.label=label;}
    @Override public String toString(){return label;}
}
