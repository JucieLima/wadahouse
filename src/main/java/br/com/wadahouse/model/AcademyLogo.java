package br.com.wadahouse.model;

/** Public application branding only; never includes institutional contacts or administrative fields. */
public record AcademyLogo(byte[] image,long revision) {
    public AcademyLogo {image=image==null?null:image.clone();}
    @Override public byte[] image(){return image==null?null:image.clone();}
}
