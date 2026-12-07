package br.com.wadahouse.view;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** Installation-level presentation preference, independent of academy records and revisions. */
public final class AppearancePreferences {
    private final Path file;
    public AppearancePreferences(Path directory){file=directory.resolve("appearance.properties");}
    public VisualTheme read() throws IOException {
        if(!Files.exists(file))return VisualTheme.KIMURA_WADA;
        Properties properties=new Properties();try(var input=Files.newInputStream(file)){properties.load(input);}
        try{return VisualTheme.valueOf(properties.getProperty("identity","KIMURA_WADA"));}
        catch(IllegalArgumentException invalid){throw new IOException("Identidade visual desconhecida. Selecione novamente nas configurações.",invalid);}
    }
    public void save(VisualTheme theme) throws IOException {try(var lease=br.com.wadahouse.config.StorageGate.read()){saveLocked(theme);}}
    private void saveLocked(VisualTheme theme) throws IOException {
        if(theme==null)throw new IllegalArgumentException("Selecione uma identidade visual.");
        Files.createDirectories(file.getParent());Path temporary=Files.createTempFile(file.getParent(),"appearance-",".tmp");
        try{
            Properties properties=new Properties();properties.setProperty("identity",theme.name());
            try(var output=Files.newOutputStream(temporary)){properties.store(output,"WadaHouse - Identidade visual");}
            try{Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException unsupported){Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temporary);}
    }
}
