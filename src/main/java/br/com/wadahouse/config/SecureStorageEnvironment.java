package br.com.wadahouse.config;

import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/** Prepare a NEW production root before Boot logging can create it with inherited generic ACLs. */
public final class SecureStorageEnvironment implements EnvironmentPostProcessor,Ordered {
    @Override public int getOrder(){return Ordered.HIGHEST_PRECEDENCE+20;}
    @Override public void postProcessEnvironment(ConfigurableEnvironment environment,SpringApplication application){
        if(!environment.matchesProfiles("production"))return;
        String configured=environment.getProperty("wadahouse.data-dir","");
        Path root=configured.isBlank()?Path.of(System.getenv().getOrDefault("ProgramData","C:\\ProgramData"),"WadaHouse"):Path.of(configured);
        if(!root.isAbsolute())throw new IllegalStateException("Informe um diretório de dados absoluto para produção.");
        try{SecureStorage.ensureRoot(root.normalize());SecureStorage.checkEnvironment(root.normalize());}
        catch(java.io.IOException e){throw new IllegalStateException("Ambiente de dados sem permissões adequadas. Use a correção assistida; preserve banco e chave.",e);}
    }
}
