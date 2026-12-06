package br.com.wadahouse.model;

public enum Role {

    // Os nomes das constantes são os códigos persistidos; rótulos são apenas para exibição.

    DEVELOPER(0, "Desenvolvedor"),
    ADMIN(1, "Administrador"),
    TEACHER(2, "Professor"),
    STUDENT(3, "Aluno");

    private final int value;
    private final String displayName;

    Role(int value, String displayName) {
        this.value = value;
        this.displayName = displayName;
    }

    /** Código auxiliar; a persistência existente utiliza name(), não este número. */
    public boolean canActAsTeacher(){return this==ADMIN||this==TEACHER;}

    public int getValue() {
        return value;
    }

    public String getDisplayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
