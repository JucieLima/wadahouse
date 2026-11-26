package br.com.wadahouse.model;

public record SoundPreferences(boolean enabled, int volume) {
    public SoundPreferences {
        if(volume<0 || volume>100)throw new IllegalArgumentException("Informe um volume de 0 a 100%.");
    }
    public static final SoundPreferences DEFAULT=new SoundPreferences(true,50);
    public record Saved(SoundPreferences preferences) { }
    public record Preview(SoundPreferences preferences) { }
}
