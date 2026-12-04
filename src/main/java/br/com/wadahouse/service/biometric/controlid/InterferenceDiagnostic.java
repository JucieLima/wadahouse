package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import br.com.wadahouse.repository.BiometricTemplateRepository;
import br.com.wadahouse.repository.StudentBiometricRepository;
import br.com.wadahouse.service.biometric.TemplateCipher;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import static CIDBio.RetCode.*;

/** One experiment within the console's existing native session. No initialization or recovery here. */
final class InterferenceDiagnostic {
    private final BuzzerPolicySdk sdk;
    private final BiometricTemplateRepository vault;
    private final StudentBiometricRepository links;
    private final BufferedReader input;
    private final DiagnosticEvidenceStore.Session report;
    private final String serial,compatibility;
    private final long reference,newId;
    private String referenceFinger,newFinger;

    private InterferenceDiagnostic(BuzzerPolicySdk sdk,BiometricTemplateRepository vault,StudentBiometricRepository links,
            BufferedReader input,DiagnosticEvidenceStore.Session report,String serial,String compatibility,long reference,long newId) {
        this.sdk=sdk;this.vault=vault;this.links=links;this.input=input;this.report=report;
        this.serial=serial;this.compatibility=compatibility;this.reference=reference;this.newId=newId;
    }

    static void run(BuzzerPolicySdk sdk,BiometricTemplateRepository vault,StudentBiometricRepository links,
            DiagnosticEvidenceStore store,BufferedReader input,PrintStream out,String serial,String compatibility,String[] parts)throws IOException {
        if(parts.length!=3)throw new IllegalArgumentException("Use TESTAR_INTERFERENCIA <ID_REFERENCIA> <NOVO_ID> com IDs positivos distintos.");
        long reference,newId;
        try { reference=Long.parseLong(parts[1]);newId=Long.parseLong(parts[2]); }
        catch(NumberFormatException e){throw new IllegalArgumentException("Informe dois IDs positivos válidos.");}
        if(reference<=0 || newId<=0 || reference==newId)throw new IllegalArgumentException("Informe dois IDs positivos distintos.");
        if(sdk.mode()!=BuzzerMode.PASSIVE)throw new IllegalArgumentException("TESTAR_INTERFERENCIA exige modo PASSIVE.");
        if(store==null)throw new IllegalStateException("Armazenamento diagnóstico indisponível; cadastro recusado.");
        if(compatibility==null)throw new IllegalStateException("Formato não informado; cadastro diagnóstico recusado.");
        vault.checkKey();
        try(var report=store.begin(serial,reference,newId,out)) {
            report.log("Compatibilidade=%s; sessão nativa existente, sem reinicialização entre etapas",compatibility);
            new InterferenceDiagnostic(sdk,vault,links,input,report,serial,compatibility,reference,newId).execute();
        }
    }

    private record Snapshot(Set<Long> ids,Map<Long,String> hashes,Map<ConfigParam,String> parameters,boolean complete) { }
    private static final class Refused extends RuntimeException {
        Refused(String message) { super(message); }
    }
    private record Frozen(String value,String hash) {
        static Frozen copy(String value) {
            if(value==null || value.isBlank())throw new IllegalStateException("Template ausente.");
            char[] buffer=value.toCharArray();
            try { String independent=new String(buffer);return new Frozen(independent,TemplateCipher.hash(independent)); }
            finally { Arrays.fill(buffer,'\0'); }
        }
    }

    private void execute()throws IOException {
        Snapshot before=null;
        long attempts=sdk.writeAttempts(),writes=sdk.nativeWrites();
        boolean enrollmentRequested=false;
        try {
            referenceFinger=selectFinger("Dedo de referência",null);
            if(referenceFinger==null)return;
            newFinger=selectFinger("Dedo do único cadastro autorizado",referenceFinger);
            if(newFinger==null)return;
            report.log("Dedos DECLARADOS referência=%s novo=%s. Nenhuma quantidade de repetições será solicitada; cadastro único.",referenceFinger,newFinger);
            report.log("ETAPA 1 — parâmetros e inventário anterior");
            before=snapshot("ANTES");
            if(!before.complete())throw new Refused("Inventário anterior incompleto; cadastro recusado.");
            requireFree(before.ids());
            if(!before.ids().contains(reference))throw new Refused("ID de referência ausente no leitor.");
            var extracted=sdk.template(reference);
            report.log("GetTemplate T ID=%d retCode=%s",reference,extracted==null?null:extracted.getRetCode());
            if(extracted==null || extracted.getRetCode()!=SUCCESS)throw new Refused("Extração de T indisponível.");
            Frozen t=Frozen.copy(extracted.getTemplate());
            var db=vault.read(serial,reference).orElseThrow(()->new Refused("Referência sem cópia SQLite; cadastro recusado."));
            describe("T aparelho",t.value(),-1);describe("T SQLite",db,-1);
            boolean equal=t.value().equals(db);
            report.log("T aparelho versus SQLite igualdadeExata=%s",equal);
            if(!equal || !t.hash().equals(before.hashes().get(reference)))throw new Refused("Referência divergente; cadastro recusado.");
            if(!ready("Retire qualquer dedo. Prepare "+referenceFinger+" (DECLARADO) ID="+reference+" para A"))return;
            var initial=capture("A dedo de referência ID="+reference);
            if(initial==null){report.log("Pré-condição não atendida: A sem captura válida. Nenhum cadastro executado.");return;}
            Frozen a=Frozen.copy(initial.getTemplate());
            boolean first=match("ANTES T versus A",t.value(),a.value());
            boolean second=matchId("ANTES A versus ID_REFERENCIA",a.value());
            if(!first || !second){report.log("Pré-condição não atendida: ambas as comparações devem retornar SUCCESS. Nenhum cadastro executado.");return;}

            report.log("ETAPA 2 — novo cadastro ID=%d; apresente OUTRO DEDO, diferente do dedo de referência ID=%d",newId,reference);
            report.log("O novo template permanecerá no leitor, sem vínculo acadêmico. Autorize digitando exatamente: CADASTRAR %d",newId);
            for(;;) {
                String confirmation=input.readLine();
                if(confirmation==null || confirmation.equals("SAIR")){report.log("Cadastro cancelado pelo operador; nenhuma escrita de template executada.");return;}
                if(confirmation.equals("CADASTRAR "+newId))break;
                report.log("Entrada inválida. Autorize somente com CADASTRAR %d ou digite SAIR para cancelar. Nenhuma chamada SDK foi realizada por esta entrada.",newId);
            }
            report.log("Autorização explícita recebida: CADASTRAR %d",newId);
            // Recheck after the operator's wait. Never overwrite an ID, including a reserved database ID.
            requireFree(readIds());
            report.requireWritable();
            enrollmentRequested=true;
            RetCode enrolled=null;
            report.log("CaptureAndEnroll INÍCIO ID=%d dedoOrientado=OUTRO_DEDO dedoDeclarado=%s modo=PASSIVE",newId,newFinger);
            try { enrolled=sdk.enroll(newId); }
            catch(RuntimeException | LinkageError e){failure("CaptureAndEnroll",e);}
            finally { report.log("CaptureAndEnroll TÉRMINO ID=%d retCode=%s",newId,enrolled==null?"SEM_RETORNO":enrolled); }
            observe("inventário imediatamente após cadastro",()->{report.log("IDs após CaptureAndEnroll=%s",readIds());return true;});
            preserveNew(); // Even a failed native return may have left a template on the device.

            report.log("ETAPA 3 — dados anteriores; nenhuma nova captura antes destas comparações");
            verifyFrozen("T",t);verifyFrozen("A",a);
            observe("releitura T",()->{
                var again=sdk.template(reference);
                report.log("GetTemplate T após ID=%d retCode=%s",reference,again==null?null:again.getRetCode());
                if(again!=null && again.getRetCode()==SUCCESS && again.getTemplate()!=null){
                    describe("T relido após",again.getTemplate(),-1);
                    report.log("T relido versus T anterior igualdadeExata=%s",t.value().equals(again.getTemplate()));
                }else report.log("Igualdade de T após cadastro NÃO CONFIRMADA.");
                return true;
            });
            match("DEPOIS T versus A preservados",t.value(),a.value());
            matchId("DEPOIS A preservada versus ID_REFERENCIA",a.value());
            match("DEPOIS autocomparação T",t.value(),t.value());
            match("DEPOIS autocomparação A",a.value(),a.value());

            report.log("ETAPA 4 — cinco capturas independentes do DEDO DE REFERÊNCIA ID=%d",reference);
            for(int i=1;i<=5;i++){
                String label="B"+i;
                if(!ready("Retire o dedo da captura anterior. Prepare "+referenceFinger+" (DECLARADO) ID="+reference+" para "+label))return;
                var captured=capture(label+" dedo de referência ID="+reference);
                if(captured==null){report.log("%s sem amostra válida; quatro comparações NÃO EXECUTADAS. Não haverá recaptura automática.",label);continue;}
                Frozen b=Frozen.copy(captured.getTemplate());
                match("T versus "+label,t.value(),b.value());
                match("A versus "+label,a.value(),b.value());
                matchId(label+" versus ID_REFERENCIA",b.value());
                match("autocomparação "+label,b.value(),b.value());
            }
            if(!identify(referenceFinger+" (DECLARADO; DEDO DE REFERÊNCIA)",reference))return;
            if(!identify(newFinger+" (DECLARADO; DEDO RECÉM-CADASTRADO)",newId))return;
            report.log("Comparações concluídas; nenhuma causa presumida e nenhuma recuperação automática.");
        }catch(Refused e){report.log("Experimento interrompido: %s",e.getMessage());}
        catch(IOException | RuntimeException | LinkageError e){failure("experimento interrompido",e);}
        finally {
            report.log("ETAPA 5 — controle final; cadastroSolicitado=%s; nenhuma exclusão/restauração automática",enrollmentRequested);
            Snapshot after=snapshot("FINAL");
            if(before!=null){
                var added=new TreeSet<>(after.ids());added.removeAll(before.ids());
                var missing=new TreeSet<>(before.ids());missing.removeAll(after.ids());
                report.log("Controle IDs adicionados=%s ausentes=%s inventárioFinalCompleto=%s",added,missing,after.complete());
                if(!after.complete())report.log("Controle final INCONCLUSIVO: inventário incompleto não comprova remoção ou alteração de templates.");
                for(long id:before.ids())report.log("Controle ID=%d hashAnterior=%s hashFinal=%s igualdade=%s",id,before.hashes().get(id),after.hashes().get(id),
                    before.hashes().containsKey(id) && after.hashes().containsKey(id)?before.hashes().get(id).equals(after.hashes().get(id)):"NÃO_CONFIRMADA");
                for(var p:ConfigParam.values())report.log("Controle parâmetro=%s anterior=%s final=%s igualdade=%s",p,before.parameters().get(p),after.parameters().get(p),
                    before.parameters().containsKey(p) && after.parameters().containsKey(p)?before.parameters().get(p).equals(after.parameters().get(p)):"NÃO_CONFIRMADA");
            }
            report.log("Auditoria BUZZER_ON modo=PASSIVE tentativasEscrita=%d chamadasEscritaSDK=%d ausênciaEscrita=%s",sdk.writeAttempts()-attempts,sdk.nativeWrites()-writes,sdk.nativeWrites()==writes);
            report.log("Amostras A e B1–B5 usadas exclusivamente em memória; somente o novo template do aparelho pode ser arquivado criptografado.");
        }
    }

    private void requireFree(Set<Long> ids) {
        if(ids.contains(newId) || vault.ids(serial).contains(newId) || links.usedIds(serial).contains(newId)
                || links.pendingDeletions(serial).stream().anyMatch(p->p.templateId()==newId))
            throw new Refused("NOVO_ID ocupado ou reservado no leitor/banco. Escolha outro ID; nenhum cadastro autorizado.");
    }
    private Set<Long> readIds() {
        var ids=sdk.templateIds();report.log("GetTemplateIDs retCode=%s",ids==null?null:ids.getRetCode());
        if(ids!=null && ids.getRetCode()==WARNING_NO_IDS_ON_DEVICE)return Set.of();
        if(ids==null || ids.getRetCode()!=SUCCESS || ids.getIDs()==null)throw new IllegalStateException("Inventário indisponível.");
        var result=new TreeSet<Long>();for(long id:ids.getIDs())result.add(id);return result;
    }
    private Snapshot snapshot(String label) {
        var parameters=new EnumMap<ConfigParam,String>(ConfigParam.class);
        for(var p:ConfigParam.values())observe(label+" parâmetro "+p,()->{
            var value=sdk.getParameter(p);
            report.log("%s GetParameter %s retCode=%s valor=%s",label,p,value==null?null:value.getRetCode(),value==null?null:value.getValue());
            if(value!=null && value.getRetCode()==SUCCESS && value.getValue()!=null)parameters.put(p,value.getValue());
            return true;
        });
        observe(label+" inventário SQLite",()->{
            var database=vault.ids(serial);report.log("%s IDs SQLite=%s",label,database);
            for(long id:database)observe(label+" SQLite ID="+id,()->{
                var stored=vault.read(serial,id);
                if(stored.isPresent())describe(label+" SQLite ID="+id,stored.get(),-1);
                else report.log("%s SQLite ID=%d cópia ausente",label,id);
                return true;
            });
            return true;
        });
        var hashes=new TreeMap<Long,String>();Set<Long> ids;
        try { ids=readIds(); }catch(RuntimeException | LinkageError e){failure(label+" IDs",e);return new Snapshot(Set.of(),hashes,parameters,false);}
        report.log("%s IDs=%s",label,ids);
        for(long id:ids)observe(label+" template ID="+id,()->{
            var value=sdk.template(id);report.log("%s GetTemplate ID=%d retCode=%s",label,id,value==null?null:value.getRetCode());
            if(value!=null && value.getRetCode()==SUCCESS && value.getTemplate()!=null && !value.getTemplate().isBlank()){
                describe(label+" ID="+id,value.getTemplate(),-1);hashes.put(id,TemplateCipher.hash(value.getTemplate()));
            }
            return true;
        });
        return new Snapshot(ids,hashes,parameters,ids.size()==hashes.size());
    }
    private void preserveNew() {
        observe("arquivamento criptografado do novo template",()->{
            var template=sdk.template(newId);report.log("GetTemplate novo ID=%d retCode=%s",newId,template==null?null:template.getRetCode());
            if(template==null || template.getRetCode()!=SUCCESS || template.getTemplate()==null || template.getTemplate().isBlank()){
                report.log("Novo template NÃO ARQUIVADO: extração indisponível. Preserve leitor, banco, chave e relatório; sem recuperação automática.");return false;
            }
            Frozen copy=Frozen.copy(template.getTemplate());describe("Novo template ID="+newId,copy.value(),-1);
            try { report.saveNewTemplate(copy.value(),compatibility); }
            catch(IOException e){failure("persistência do novo template NÃO CONFIRMADA",e);return false;}
            return true;
        });
    }
    private boolean ready(String instruction)throws IOException {
        report.log("%s. Pressione Enter para armar a captura; depois apresente o dedo. SAIR ou fim da entrada cancela.",instruction);
        for(;;) {
            String line=input.readLine();
            if(line==null || line.equals("SAIR")){report.log("Captura/identificação cancelada pelo operador.");return false;}
            if(line.isEmpty()){report.log("APRESENTE AGORA o dedo declarado na orientação anterior. Aguarde o timeout natural.");return true;}
            report.log(DiagnosticBatch.INVALID);
        }
    }
    private String selectFinger(String label,String different)throws IOException {
        report.log("%s — selecione o número; SAIR cancela:",label);
        for(int n=0;n<DiagnosticBatch.FINGERS.size();n++)report.log("%d. %s",n+1,DiagnosticBatch.FINGERS.get(n));
        for(;;) {
            String line=input.readLine();if(line==null || line.equals("SAIR"))return null;
            try {
                int n=Integer.parseInt(line);
                if(n>=1 && n<=10 && !DiagnosticBatch.FINGERS.get(n-1).equals(different))return DiagnosticBatch.FINGERS.get(n-1);
            }catch(NumberFormatException ignored){ }
            report.log("Entrada inválida. Escolha um dedo de 1 a 10, distinto do outro dedo informado; SAIR cancela.");
        }
    }
    private Template capture(String label) {
        try {
            var result=sdk.captureTemplate();
            report.log("%s CaptureImageAndTemplate retCode=%s qualidade=%s",label,result==null?null:result.getRetCode(),result==null?"não informada":result.getQuality());
            if(result!=null && result.getTemplate()!=null)describe(label,result.getTemplate(),result.getQuality());
            return result!=null && result.getRetCode()==SUCCESS && result.getTemplate()!=null && !result.getTemplate().isBlank()?result:null;
        }catch(RuntimeException | LinkageError e){failure(label+" captura",e);return null;}
    }
    private boolean match(String label,String first,String second) {
        return observe(label,()->{
            var result=sdk.matchTemplates(first,second);
            report.log("MatchTemplates %s retCode=%s score=%s",label,result==null?null:result.getRetCode(),result==null?"não informado":result.getScore());
            return result!=null && result.getRetCode()==SUCCESS;
        });
    }
    private boolean matchId(String label,String sample) {
        return observe(label,()->{
            var result=sdk.matchTemplateById(reference,sample);
            report.log("MatchTemplateByID %s ID=%d retCode=%s score=%s",label,reference,result==null?null:result.getRetCode(),result==null?"não informado":result.getScore());
            return result!=null && result.getRetCode()==SUCCESS;
        });
    }
    private boolean identify(String finger,long expected)throws IOException {
        if(!ready("Identificação convencional: prepare "+finger+" ID esperado="+expected))return false;
        observe("identificação "+finger,()->{
            var result=sdk.identify();
            report.log("CaptureAndIdentify dedoOrientado=%s ID_esperado=%d retCode=%s ID_retornado=%s score=%s qualidade=%s correspondeEsperado=%s",finger,expected,
                result==null?null:result.getRetCode(),result==null?"não informado":result.getId(),result==null?"não informado":result.getScore(),result==null?"não informada":result.getQuality(),
                result!=null && result.getRetCode()==SUCCESS && result.getId()==expected);
            return true;
        });
        return true;
    }
    private void verifyFrozen(String label,Frozen value) {
        String now=TemplateCipher.hash(value.value());
        report.log("Memória %s hashAnterior=%s hashAtual=%s igualdade=%s",label,value.hash(),now,value.hash().equals(now));
        if(!value.hash().equals(now))throw new IllegalStateException("Integridade da amostra em memória divergente.");
    }
    private void describe(String label,String value,int quality) {
        report.log("%s tamanhoCaracteres=%d tamanhoUtf8Bytes=%d SHA-256=%s qualidade=%s",label,value.length(),value.getBytes(StandardCharsets.UTF_8).length,TemplateCipher.hash(value),quality<0?"não informada":quality);
    }
    private boolean observe(String label,Supplier<Boolean> action) {
        try { return action.get(); }
        catch(RuntimeException | LinkageError e){failure(label,e);return false;}
    }
    private void failure(String label,Throwable error) {
        // Native exception messages may contain arguments; log only the type, never template material.
        report.log("%s retCode=SEM_RETORNO exceção=%s; resultado não confirmado; sem recuperação automática",label,error.getClass().getSimpleName());
    }
}
