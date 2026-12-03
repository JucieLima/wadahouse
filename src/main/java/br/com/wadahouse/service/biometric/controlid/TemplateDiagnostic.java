package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.config.InstallationLock;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.TemplateCipher;
import java.io.*;
import java.nio.file.*;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.SQLiteDataSource;
import static CIDBio.RetCode.*;

/** Standalone operator tool. No monitor, Spring context, parameter writes or buzzer changes. */
public final class TemplateDiagnostic {
    private TemplateDiagnostic() { }
    public static void main(String[] args) throws Exception {
        DiagnosticConsole.configureUtf8();
        if(args.length!=2)throw new IllegalArgumentException("Informe o diretório de dados existente e a porta, por exemplo: C:\\dados COM5.");
        Path directory=Path.of(args[0]).toAbsolutePath().normalize();
        if(!Files.isRegularFile(directory.resolve("wadahouse.db")))throw new IllegalArgumentException("Banco existente não encontrado. Confira o diretório; nenhum banco foi criado.");
        try(var lock=new InstallationLock(directory)) {
            var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+directory.resolve("wadahouse.db"));
            source.setEnforceForeignKeys(true);source.setBusyTimeout(5000);
            var jdbc=new JdbcTemplate(source);
            var cipher=new TemplateCipher(new br.com.wadahouse.service.biometric.BiometricKeyFiles(directory));
            var vault=new BiometricTemplateRepository(jdbc,cipher);vault.initialize();
            var links=new StudentBiometricRepository(jdbc,null,null);
            run(new NativeControlIdSdk(),args[1],vault,links,new BufferedReader(new InputStreamReader(System.in,java.nio.charset.StandardCharsets.UTF_8)),System.out,new DiagnosticEvidenceStore(directory,cipher));
        }
    }
    static void run(ControlIdSdk delegate,String port,BiometricTemplateRepository vault,StudentBiometricRepository links,BufferedReader input,PrintStream out)throws IOException {
        run(delegate,port,vault,links,input,out,null);
    }
    static void run(ControlIdSdk delegate,String port,BiometricTemplateRepository vault,StudentBiometricRepository links,BufferedReader input,PrintStream out,DiagnosticEvidenceStore evidence)throws IOException {
        var sdk=new BuzzerPolicySdk(delegate,BuzzerMode.PASSIVE);
        out.println("Diagnóstico biométrico — "+OffsetDateTime.now()+" — SDK Java 1.7.0");
        out.println("Sessão exclusiva de diagnóstico: monitor inativo. Nenhum parâmetro será alterado.");
        var code=sdk.setSerialPort(port);out.println("SetSerialCommPort: "+code);
        if(code!=SUCCESS)throw new IllegalStateException("Não foi possível configurar a porta. Confira a porta serial e a instalação do SDK.");
        code=sdk.initialize();out.println("Init: "+code);
        if(code!=SUCCESS)throw new IllegalStateException("Não foi possível iniciar o leitor. Confira a conexão USB e feche outros programas que utilizam o equipamento.");
        try {
            var info=sdk.information();out.printf("GetDeviceInfo: %s modelo=%s firmware=%s série=%s%n",info.getRetCode(),info.getModel(),info.getVersion(),info.getSerialNumber());
            if(info.getRetCode()!=SUCCESS || info.getSerialNumber()==null || info.getSerialNumber().isBlank())throw new IllegalStateException("Não foi possível confirmar o equipamento. Confira o leitor e tente novamente.");
            String serial=info.getSerialNumber();
            String compatibility=null;
            for(var p:CIDBio.ConfigParam.values()) {
                var result=sdk.getParameter(p);out.printf("GetParameter %s: %s valor=%s%n",p,result.getRetCode(),result.getValue());
                if(p==CIDBio.ConfigParam.TEMPLATE_FORMAT && result.getRetCode()==SUCCESS && result.getValue()!=null && !result.getValue().isBlank())
                    compatibility="SDK Java 1.7.0; modelo="+info.getModel()+"; firmware="+info.getVersion()+"; formato="+result.getValue();
            }
            inventory(sdk,serial,vault,out);
            out.println("Exclusões pendentes: "+links.pendingDeletions(serial));
            help(out);
            for(String line;(line=input.readLine())!=null;) {
                out.println("Teste: "+OffsetDateTime.now());
                String[] parts=line.strip().split("\\s+");String command=parts[0];
                if(command.equals("SAIR"))break;
                try {
                    switch(command) {
                        case "INVENTARIO" -> inventory(sdk,serial,vault,out);
                        case "AUTOCOMPARAR" -> selfCompare(sdk,serial,id(parts),vault,out);
                        case "TESTAR_INTERFERENCIA" -> {
                            try { InterferenceDiagnostic.run(sdk,vault,links,evidence,input,out,serial,compatibility,parts); }
                            catch(IOException e){out.println("Não foi possível abrir/gravar as evidências de diagnóstico. Confira o armazenamento antes de repetir. Nenhuma recuperação automática foi executada.");}
                        }
                        case "TESTAR_CAPTURA", "TESTAR_DISTINTOS" -> {
                            if(parts.length!=1)throw new IllegalArgumentException("Use "+command+" sem argumentos.");
                            testCaptures(sdk,input,out,command.equals("TESTAR_DISTINTOS"));
                        }
                        case "IMPORTAR" -> {
                            if(compatibility==null)throw new IllegalStateException("Formato não informado; importação recusada.");
                            vault.checkKey();
                            for(var a:links.forDevice(serial)) {
                                try {
                                    var template=sdk.template(a.templateId());out.printf("GetTemplate id=%d: %s%n",a.templateId(),template.getRetCode());
                                    var second=sdk.template(a.templateId());out.printf("GetTemplate confirmação id=%d: %s%n",a.templateId(),second.getRetCode());
                                    if(template.getRetCode()!=SUCCESS || second.getRetCode()!=SUCCESS || template.getTemplate()==null || !template.getTemplate().equals(second.getTemplate()))throw new IllegalStateException("Extração não confirmada.");
                                    vault.store(a,template.getTemplate(),compatibility);out.println("Importação confirmada ID="+a.templateId());
                                } catch(RuntimeException e) { out.println("Importação ID="+a.templateId()+": "+e.getMessage()); }
                            }
                            out.println("IDs sem vínculo: use Vincular ID existente no cadastro do aluno, informando o dedo. Nenhum titular foi inferido.");
                        }
                        case "COMPARAR" -> {
                            long id=id(parts);var stored=vault.read(serial,id);
                            out.println("Apresente a digital; aguarde o timeout natural. A captura não cadastra um template.");
                            var sample=sdk.captureTemplate();out.printf("CaptureImageAndTemplate: %s qualidade=%d%n",sample.getRetCode(),sample.getQuality());
                            if(sample.getRetCode()==SUCCESS && sample.getTemplate()!=null && !sample.getTemplate().isBlank()) {
                                describe("Template capturado",sample.getTemplate(),out);
                                if(stored.isPresent()) {
                                    describe("Template SQLite",stored.get(),out);
                                    var db=sdk.matchTemplates(sample.getTemplate(),stored.get());out.printf("MatchTemplates banco ID=%d: %s score=%d%n",id,db.getRetCode(),db.getScore());
                                } else out.println("Comparação com banco não executada: ID="+id+" sem cópia local.");
                                var device=sdk.matchTemplateById(id,sample.getTemplate());out.printf("MatchTemplateByID aparelho ID=%d: %s score=%d%n",id,device.getRetCode(),device.getScore());
                            }
                        }
                        case "IDENTIFICAR" -> {
                            out.println("Apresente a digital; aguarde o timeout natural.");var result=sdk.identify();
                            out.printf("CaptureAndIdentify: %s ID=%d score=%d qualidade=%d%n",result.getRetCode(),result.getId(),result.getScore(),result.getQuality());
                        }
                        case "RESTAURAR" -> {
                            long id=id(parts);var template=vault.read(serial,id).orElseThrow(()->new IllegalArgumentException("ID ausente no banco."));
                            if(links.pendingDeletions(serial).stream().anyMatch(p->p.templateId()==id))throw new IllegalStateException("Há exclusão pendente para esse ID. Confira a manutenção antes de restaurar.");
                            if(compatibility==null || !compatible(vault,serial,id,compatibility))throw new IllegalStateException("Compatibilidade divergente. Restauração recusada; investigue o equipamento.");
                            out.println("Pode substituir o ID selecionado. Autorize digitando exatamente: RESTAURAR "+serial+" "+id);
                            if(!("RESTAURAR "+serial+" "+id).equals(input.readLine())) { out.println("Restauração cancelada.");break; }
                            var result=sdk.saveTemplate(id,template);out.printf("SaveTemplate ID=%d: %s%n",id,result);
                            var check=sdk.template(id);out.printf("GetTemplate confirmação ID=%d: %s; integridade=%s%n",id,check.getRetCode(),check.getRetCode()==SUCCESS && template.equals(check.getTemplate())?"CONFIRMADA":"DIVERGENTE/PENDENTE — não repita sem conferir");
                        }
                        default -> { out.println("Comando inválido.");help(out); }
                    }
                } catch(RuntimeException e) { out.println("Operação não concluída: "+e.getMessage()); }
            }
        } finally { out.println("Terminate: "+sdk.terminate()); }
    }
    private static void help(PrintStream out) {
        out.println("Comandos: INVENTARIO, IMPORTAR, COMPARAR <ID>, AUTOCOMPARAR <ID>, TESTAR_CAPTURA, TESTAR_DISTINTOS, TESTAR_INTERFERENCIA <ID_REFERENCIA> <NOVO_ID>, IDENTIFICAR, RESTAURAR <ID>, SAIR.");
    }

    private static void selfCompare(ControlIdSdk sdk,String serial,long id,BiometricTemplateRepository vault,PrintStream out) {
        var extracted=sdk.template(id);
        out.printf("AUTOCOMPARAR GetTemplate ID=%d: %s%n",id,extracted.getRetCode());
        if(extracted.getRetCode()!=SUCCESS || !describe("Template extraído",extracted.getTemplate(),out)) {
            out.println("Autocomparação não executada: extração indisponível. Nenhuma captura foi solicitada.");return;
        }
        String template=extracted.getTemplate();
        match(sdk,template,template,"extraído versus ele mesmo ID="+id,out);
        var device=sdk.matchTemplateById(id,template);
        out.printf("MatchTemplateByID ID=%d versus template extraído: %s score=%d%n",id,device.getRetCode(),device.getScore());
        var stored=vault.read(serial,id);
        if(stored.isEmpty()) { out.println("Cópia SQLite ID="+id+": AUSENTE; comparação com banco não executada.");return; }
        out.println("Cópia SQLite ID="+id+": recuperada; igualdade exata="+template.equals(stored.get()));
        if(describe("Template SQLite",stored.get(),out))match(sdk,template,stored.get(),"extraído versus SQLite ID="+id,out);
    }

    private static void testCaptures(ControlIdSdk sdk,BufferedReader input,PrintStream out,boolean distinct)throws IOException {
        String command=distinct?"TESTAR_DISTINTOS":"TESTAR_CAPTURA";
        out.println(command+": apresente o primeiro dedo. Aguarde o timeout natural; não haverá cadastro nem persistência.");
        var first=sdk.captureTemplate();
        if(!captureDetails("Primeira captura",first,out))return;
        if(!distinct)match(sdk,first.getTemplate(),first.getTemplate(),"primeira captura versus ela mesma",out);
        out.println(distinct
                ?"Retire o primeiro dedo. Prepare OUTRO DEDO para o controle negativo e pressione Enter; digite SAIR para cancelar."
                :"Retire o dedo. Prepare o MESMO DEDO para a segunda captura e pressione Enter; digite SAIR para cancelar.");
        String next=input.readLine();
        if(next==null || !next.isBlank()) { out.println("Segunda captura cancelada; amostras descartadas da operação.");return; }
        out.println("Apresente agora "+(distinct?"o OUTRO DEDO.":"o MESMO DEDO."));
        var second=sdk.captureTemplate();
        if(!captureDetails("Segunda captura",second,out))return;
        match(sdk,first.getTemplate(),second.getTemplate(),distinct?"dedos distintos (controle negativo)":"primeira versus segunda captura",out);
        if(!distinct)match(sdk,second.getTemplate(),second.getTemplate(),"segunda captura versus ela mesma",out);
        out.println("Teste concluído. Templates usados somente em memória; resultados não comprovam reconhecimento convencional.");
    }

    private static boolean captureDetails(String label,CIDBio.Template template,PrintStream out) {
        out.printf("%s CaptureImageAndTemplate: %s qualidade=%d%n",label,template.getRetCode(),template.getQuality());
        boolean present=describe(label,template.getTemplate(),out);
        if(template.getRetCode()==SUCCESS && present)return true;
        out.println("Comparações restantes não executadas: captura sem template válido. Execute o comando novamente quando desejar.");return false;
    }

    /** Validation is observational: never strip, re-encode or replace the SDK string passed to matching. */
    private static boolean describe(String label,String template,PrintStream out) {
        if(template==null || template.isBlank()) {
            out.printf("%s: template ausente; tamanhoCaracteres=%d tamanhoUtf8Bytes=%d Base64=INVÁLIDA%n",label,
                    template==null?0:template.length(),template==null?0:template.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
            return false;
        }
        String base64="INVÁLIDA";int decodedLength=0;
        try {
            byte[] decoded=Base64.getDecoder().decode(template);
            try { decodedLength=decoded.length;base64="VÁLIDA"; }
            finally { Arrays.fill(decoded,(byte)0); }
        } catch(IllegalArgumentException ignored) { /* Do not print decoder exceptions or any template content. */ }
        out.printf("%s: tamanhoCaracteres=%d tamanhoUtf8Bytes=%d Base64=%s tamanhoDecodificadoBytes=%d%n",
                label,template.length(),template.getBytes(java.nio.charset.StandardCharsets.UTF_8).length,base64,decodedLength);
        if(base64.equals("INVÁLIDA"))out.println("Representação Base64 inválida; as comparações usarão o conteúdo original, sem correção, para diagnóstico do SDK.");
        return true;
    }

    private static void match(ControlIdSdk sdk,String first,String second,String label,PrintStream out) {
        var result=sdk.matchTemplates(first,second);
        out.printf("MatchTemplates %s: %s score=%d%n",label,result.getRetCode(),result.getScore());
    }
    private static boolean compatible(BiometricTemplateRepository vault,String serial,long id,String compatibility) { return vault.compatibility(serial,id).equals(compatibility); }
    private static long id(String[] parts) {
        if(parts.length!=2)throw new IllegalArgumentException("Informe um único ID positivo.");
        try { long id=Long.parseLong(parts[1]);if(id>0)return id; }catch(NumberFormatException ignored) { }
        throw new IllegalArgumentException("Informe um ID positivo válido.");
    }
    static void inventory(ControlIdSdk sdk,String serial,BiometricTemplateRepository vault,PrintStream out) {
        Set<Long> database=vault.ids(serial);out.println("IDs no banco (leitor selecionado): "+database);
        var ids=sdk.templateIds();out.println("GetTemplateIDs: "+ids.getRetCode());
        if(ids.getRetCode()!=SUCCESS && ids.getRetCode()!=WARNING_NO_IDS_ON_DEVICE)return;
        if(ids.getRetCode()==SUCCESS && ids.getIDs()==null){out.println("Inventário incompleto: SDK não devolveu IDs.");return;}
        Set<Long> device=new TreeSet<>();if(ids.getIDs()!=null)for(long id:ids.getIDs())device.add(id);
        out.println("IDs no equipamento: "+device);
        var all=new TreeSet<>(database);all.addAll(device);
        for(long id:all) {
            try {
                var db=vault.read(serial,id);
                if(!device.contains(id)){out.println("ID="+id+" AUSENTE NO EQUIPAMENTO");continue;}
                var t=sdk.template(id);out.printf("GetTemplate ID=%d: %s%n",id,t.getRetCode());
                if(t.getRetCode()!=SUCCESS || t.getTemplate()==null || t.getTemplate().isBlank()){out.println("ID="+id+" EXTRAÇÃO INVÁLIDA");continue;}
                String hash=TemplateCipher.hash(t.getTemplate());out.printf("ID=%d SHA-256 aparelho=%s banco=%s integridade=%s%n",id,hash,db.map(TemplateCipher::hash).orElse("AUSENTE"),db.isEmpty()?"SEM CÓPIA LOCAL":db.get().equals(t.getTemplate())?"IGUAL":"DIVERGENTE");
            } catch(RuntimeException e) { out.println("ID="+id+" integridade não confirmada: "+e.getMessage()); }
        }
        out.println("Identificação e comparações diretas: executar comandos correspondentes; hashes iguais não comprovam reconhecimento.");
    }
}
