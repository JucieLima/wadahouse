package br.com.wadahouse.model;

/** Identidade local sem senha ou hash. Um único papel e vínculo opcional a aluno. */
public record User(long id, String username, Role role, boolean active, Long studentId, UserProfile profile) {
    public String name() { return profile.name(); }
    public boolean passwordChangeRequired() { return profile.passwordChangeRequired(); }
}
