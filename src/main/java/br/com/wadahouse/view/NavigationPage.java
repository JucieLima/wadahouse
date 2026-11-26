package br.com.wadahouse.view;

public enum NavigationPage {
    DASHBOARD("Visão geral da academia", "Resumo operacional com dados registrados", "Painel operacional",
            "Alunos, turmas, aulas e presenças registradas no contexto do usuário."),
    STUDENTS("Alunos", "Pessoas que fazem parte do tatame", "Seus alunos, em um só lugar",
            "Cadastre, pesquise e acompanhe os alunos da academia."),
    PLANS("Planos e Mensalidades", "Organização dos planos da academia", "Uma gestão mais organizada",
            "Os planos e o acompanhamento de mensalidades serão disponibilizados em uma próxima etapa."),
    CLASSES("Turmas e Horários", "Organização das turmas, professores e programação semanal", "Turmas da academia",
            "Gestão das turmas e horários regulares. Aulas e frequência serão disponibilizadas nas próximas etapas."),
    SESSIONS("Aulas e Frequência", "Aulas concretas e histórico acadêmico", "Aulas e Frequência",
            "Gestão de aulas, frequência manual e monitor biométrico.");

    private final String title;
    private final String subtitle;
    private final String heading;
    private final String description;

    NavigationPage(String title, String subtitle, String heading, String description) {
        this.title = title;
        this.subtitle = subtitle;
        this.heading = heading;
        this.description = description;
    }

    public String title() { return title; }
    public String subtitle() { return subtitle; }
    public String heading() { return heading; }
    public String description() { return description; }
}
