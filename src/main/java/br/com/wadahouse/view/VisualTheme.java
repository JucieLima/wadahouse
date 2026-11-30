package br.com.wadahouse.view;

public enum VisualTheme {
    KIMURA_WADA("Kimura Wada — Vermelho e preto","kimura-wada.css"),
    ORIGINAL("WadaHouse — Tema original","original.css");
    private final String label,file;
    VisualTheme(String label,String file){this.label=label;this.file=file;}
    public String stylesheet(){return "/css/themes/"+file;}
    @Override public String toString(){return label;}
}
