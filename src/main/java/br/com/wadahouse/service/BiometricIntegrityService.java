package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.*;
import java.util.*;
import java.util.concurrent.CompletionException;
import java.util.function.*;
import org.springframework.stereotype.Service;

/** Matching policy. Native callers must retain StudentBiometricService's gate for the whole check/write. */
@Service
public final class BiometricIntegrityService {
    public record Check(long total,long valid,List<String> failures){public boolean complete(){return failures.isEmpty();}}
    public record Conflict(String first,String firstStudent,String firstFinger,String firstOrigin,
                           String second,String secondStudent,String secondFinger,String secondOrigin,String result,String situation) { }
    public record Audit(List<Conflict> conflicts,long compared,long planned,boolean complete,String message,String failureCode) { }
    private record Evidence(String serial,long id,long student,String finger,String origin,String content){
        String key(){return serial+" / "+id;}
        @Override public String toString(){return key()+" [conteúdo protegido]";}
    }
    private final BiometricTemplateRepository templates;
    private final StudentBiometricRepository associations;
    private final StudentRepository students;
    private final AuthorizationService authorization;
    public BiometricIntegrityService(BiometricTemplateRepository templates,StudentBiometricRepository associations,StudentRepository students,AuthorizationService authorization){
        this.templates=templates;this.associations=associations;this.students=students;this.authorization=authorization;
    }
    public Check verifyLocal(){
        authorization.require(Permission.MANAGE_BIOMETRICS);
        var refs=templates.references();var failures=new ArrayList<String>();long valid=0;
        if(refs.isEmpty())templates.checkKey();
        for(var ref:refs){
            try{
                var plain=templates.read(ref.serial(),ref.id()).orElseThrow();validate(plain);
                if(students.find(ref.student()).isEmpty())throw new IllegalStateException();
                var link=associations.find(ref.serial(),ref.id());
                if(link.isPresent()&&(link.get().studentId()!=ref.student()||!link.get().fingerLabel().equals(ref.finger())))throw new IllegalStateException();
                valid++;
            }catch(RuntimeException failure){failures.add(ref.serial()+" / "+ref.id()+": integridade ou titularidade não confirmada; preserve banco e chave.");}
        }
        for(var link:associations.all())if(!templates.contains(link.deviceSerial(),link.templateId()))failures.add(link.deviceSerial()+" / "+link.templateId()+": vínculo sem conteúdo criptografado local; use Importar conteúdo do leitor após conferir a titularidade.");
        return new Check(refs.size(),valid,List.copyOf(failures));
    }
    private static void validate(String content){
        if(content==null||content.isBlank()||content.length()>1024*1024)throw new IllegalStateException("Template inválido; preserve os dados e regularize antes de continuar.");
        byte[] plain=null;
        try{plain=Base64.getDecoder().decode(content);if(plain.length==0)throw new IllegalArgumentException();}
        catch(IllegalArgumentException e){throw new IllegalStateException("Template inválido; a comparação foi interrompida. Regularize o inventário.");}
        finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
    }
    private static <T>T await(java.util.concurrent.CompletableFuture<T> future){
        try{return future.join();}catch(CompletionException e){if(e.getCause() instanceof RuntimeException cause)throw cause;throw e;}
    }
    private List<Evidence> evidence(BiometricReader reader,String serial,Set<Long> ids,Runnable checkpoint){
        var result=new ArrayList<Evidence>();var exact=new HashMap<Long,Evidence>();var validated=new HashSet<String>();
        templates.checkKey();
        for(var link:associations.all())if(!templates.contains(link.deviceSerial(),link.templateId())&&!(link.deviceSerial().equals(serial)&&ids.contains(link.templateId())))throw new IllegalStateException("Comparação inconclusiva: vínculo ID "+link.templateId()+" sem conteúdo no banco e ausente do leitor conectado. Regularize o vínculo/importação antes de cadastrar outra digital.");
        for(var ref:templates.references()){
            checkpoint.run();String content=templates.read(ref.serial(),ref.id()).orElseThrow();validate(content);validateMatching(reader,content,validated);
            var e=new Evidence(ref.serial(),ref.id(),ref.student(),ref.finger(),ref.serial().equals(serial)&&ids.contains(ref.id())?"Banco; presença no leitor ainda sem conferir conteúdo":"Somente banco / outro leitor",content);
            result.add(e);if(ref.serial().equals(serial))exact.put(ref.id(),e);
        }
        for(long id:ids){
            checkpoint.run();String content=await(reader.exportTemplate(id));validate(content);validateMatching(reader,content,validated);
            var local=exact.get(id);
            if(local!=null&&TemplateCipher.hash(local.content()).equals(TemplateCipher.hash(content))){
                result.set(result.indexOf(local),new Evidence(serial,id,local.student(),local.finger(),"Banco e leitor: conteúdo idêntico",content));continue;
            }
            var link=associations.find(serial,id);
            result.add(new Evidence(serial,id,link.map(StudentBiometric::studentId).orElse(0L),link.map(StudentBiometric::fingerLabel).orElse("Não informado"),local==null?"Leitor":"Leitor: conteúdo divergente do banco",content));
        }
        return result;
    }
    private static void validateMatching(BiometricReader reader,String content,Set<String> validated){
        if(validated.add(TemplateCipher.hash(content))&&!await(reader.matches(content,content)))throw new IllegalStateException("Template inválido ou comparação inconclusiva na autoconferência do SDK. Nenhum cadastro será efetivado; regularize o inventário.");
    }
    void requireUnique(BiometricReader reader,String serial,String candidate,Long exclude,Runnable checkpoint,Consumer<String> progress){
        validate(candidate);var ids=new TreeSet<>(await(reader.templateIds()));
        var all=evidence(reader,serial,ids,checkpoint);int n=0;
        for(var e:all){
            checkpoint.run();progress.accept("Verificando duplicidade "+(++n)+" de "+all.size()+"…");
            if(exclude!=null&&e.serial().equals(serial)&&e.id()==exclude){
                if(!TemplateCipher.hash(e.content()).equals(TemplateCipher.hash(candidate)))throw new IllegalStateException("Conteúdo divergente no ID selecionado. Regularize o inventário antes de vincular.");
                continue;
            }
            if(await(reader.matches(candidate,e.content())))throw new IllegalStateException("Esta impressão digital já existe: "+owner(e)+", ID "+e.id()+" ("+e.origin()+"). Cadastro bloqueado; confira a titularidade e regularize o inventário. Não há opção de ignorar a proteção.");
        }
        checkpoint.run();
        if(!ids.equals(new TreeSet<>(await(reader.templateIds()))))throw new IllegalStateException("O inventário mudou durante a conferência. Atualize e repita a operação; nada foi gravado.");
    }
    private String owner(Evidence e){return e.student()==0?"sem vínculo local":students.find(e.student()).map(Student::fullName).orElse("titular não localizado");}
    Audit audit(BiometricReader reader,String serial,BooleanSupplier canceled,Consumer<String> progress,Runnable checkpoint){
        var conflicts=new ArrayList<Conflict>();long compared=0,planned=0;
        try{
            var ids=new TreeSet<>(await(reader.templateIds()));
            Runnable check=()->{checkpoint.run();if(canceled.getAsBoolean())throw new java.util.concurrent.CancellationException();};
            var all=evidence(reader,serial,ids,check);planned=(long)all.size()*(all.size()-1)/2;
            for(int i=0;i<all.size();i++)for(int j=i+1;j<all.size();j++){
                check.run();var a=all.get(i);var b=all.get(j);progress.accept("Comparando "+(compared+1)+" de "+planned+" pares…");
                boolean matching=await(reader.matches(a.content(),b.content()));compared++;
                if(matching)conflicts.add(new Conflict(a.key(),owner(a),a.finger(),a.origin(),b.key(),owner(b),b.finger(),b.origin(),"Correspondência positiva pelo SDK",a.student()==0||b.student()==0?"Envolve template sem vínculo":a.student()==b.student()?"Mesmo aluno":"Alunos diferentes"));
            }
            check.run();if(!ids.equals(new TreeSet<>(await(reader.templateIds()))))throw new IllegalStateException();
            return new Audit(List.copyOf(conflicts),compared,planned,true,"Auditoria concluída; nenhuma alteração realizada.","");
        }catch(java.util.concurrent.CancellationException e){return new Audit(List.copyOf(conflicts),compared,planned,false,"Auditoria interrompida pelo operador; resultados parciais, nenhuma alteração realizada.","CANCELED");}
        catch(RuntimeException e){return new Audit(List.copyOf(conflicts),compared,planned,false,"Auditoria inconclusiva por falha técnica ou inventário alterado. Confira comunicação, chave e integridade antes de repetir.",e instanceof BiometricException bio&&bio.reason()==BiometricException.Reason.COMMUNICATION?"COMMUNICATION":"INCONCLUSIVE");}
    }
}
