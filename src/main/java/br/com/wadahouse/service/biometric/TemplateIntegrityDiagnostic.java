package br.com.wadahouse.service.biometric;

import br.com.wadahouse.config.InstallationLock;
import br.com.wadahouse.repository.BiometricTemplateRepository;
import java.nio.file.*;
import java.util.*;
import org.sqlite.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Independent read-only decryption proof, without SDK, Spring startup or schema initialization. */
public final class TemplateIntegrityDiagnostic {
    private TemplateIntegrityDiagnostic(){}
    public static void main(String[] args){
        System.setOut(new java.io.PrintStream(System.out,true,java.nio.charset.StandardCharsets.UTF_8));
        if(args.length!=1)throw new IllegalArgumentException("Informe o diretório existente de dados da instalação.");
        Path root=Path.of(args[0]).toAbsolutePath().normalize();
        try{
            Path database=root.resolve("database/wadahouse.db");if(!Files.isRegularFile(database))throw new IllegalArgumentException("Banco existente não encontrado; nenhum arquivo foi criado.");
            try(var primary=new InstallationLock(root,"installation.lock");var biometric=new InstallationLock(root.resolve("config"))){
                var config=new SQLiteConfig();config.setReadOnly(true);var source=new SQLiteDataSource(config);source.setUrl("jdbc:sqlite:"+database);
                var jdbc=new JdbcTemplate(source);var files=new BiometricKeyFiles(root.resolve("config"),root.resolve("security/biometric.key"),()->System.getProperty("wadahouse.biometric.key-file",""));
                var templates=new BiometricTemplateRepository(jdbc,new TemplateCipher(files));
                int verified=templates.validateCandidate(files.activePath());int failures=0;
                for(var ref:templates.references()){
                    byte[] plain=null;try{plain=Base64.getDecoder().decode(templates.read(ref.serial(),ref.id()).orElseThrow());if(plain.length==0)throw new IllegalArgumentException();}
                    catch(RuntimeException e){failures++;}finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
                }
                int inconsistent=jdbc.queryForObject("SELECT count(*) FROM biometric_template t LEFT JOIN student s ON s.id=t.student_id LEFT JOIN student_biometrics b ON b.device_serial=t.device_serial AND b.template_id=t.template_id WHERE s.id IS NULL OR (b.id IS NOT NULL AND (b.student_id<>t.student_id OR b.finger_label<>t.finger_label))",Integer.class);
                int missing=jdbc.queryForObject("SELECT count(*) FROM student_biometrics b LEFT JOIN biometric_template t ON t.device_serial=b.device_serial AND t.template_id=b.template_id WHERE t.template_id IS NULL",Integer.class);
                if(failures!=0||inconsistent!=0||missing!=0)throw new IllegalStateException("Há registros inválidos ou vínculos divergentes. Preserve banco e chave; nenhum conteúdo foi alterado.");
                System.out.println("Templates verificados: "+verified+". Chave disponível, autenticação AES-GCM, hashes SHA-256 e vínculos conferidos. Leitor não acessado; isto não comprova presença ou similaridade no equipamento.");
            }
        }catch(Exception e){System.out.println("Verificação não concluída: "+e.getMessage()+" Preserve os dados e a chave original.");System.exit(1);}
    }
}
