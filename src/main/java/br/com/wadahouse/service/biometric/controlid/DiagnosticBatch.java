package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import java.util.*;
import java.util.function.*;
import br.com.wadahouse.service.biometric.TemplateCipher;
import static CIDBio.RetCode.*;

/** Synchronous console state machine. Only its six read operations can be repeated. */
final class DiagnosticBatch {
    static final Set<String> COMMANDS=Set.of("IDENTIFICAR","COMPARAR","AUTOCOMPARAR","TESTAR_CAPTURA","TESTAR_DISTINTOS","INVENTARIO");
    static final String MENU="Menu principal: IDENTIFICAR, COMPARAR, AUTOCOMPARAR, TESTAR_CAPTURA, TESTAR_DISTINTOS, INVENTARIO. SAIR encerra a sessão SDK.";
    static final String INVALID="Entrada inválida. Existe uma bateria de testes em andamento. Pressione Enter para continuar ou digite SAIR para cancelar.";
    static final List<String> FINGERS=List.of("Polegar direito","Indicador direito","Médio direito","Anelar direito","Mínimo direito","Polegar esquerdo","Indicador esquerdo","Médio esquerdo","Anelar esquerdo","Mínimo esquerdo");
    enum State { CONFIGURANDO, AGUARDANDO_CAPTURA, CAPTURANDO, EXECUTANDO, CONSOLIDANDO, MENU, ERRO_CRITICO }
    private static final class Canceled extends RuntimeException { }
    private static final class Critical extends RuntimeException { }
    private static final class Attempt {
        final int number;final long started=System.nanoTime();
        boolean performed,success;int invalid;long duration;
        final List<Integer> scores=new ArrayList<>(),qualities=new ArrayList<>();
        final List<Long> wrongIds=new ArrayList<>();final List<String> events=new ArrayList<>();
        Attempt(int number){this.number=number;}
    }
    private final String command;private final ControlIdSdk sdk;private final LongPredicate allowed;
    private final BufferedReader input;private final PrintStream out;private final LongFunction<Optional<String>> database;
    private final List<Attempt> results=new ArrayList<>();private final long started=System.nanoTime();
    private State state=State.CONFIGURANDO;private int total;private Long expected;private String finger="não se aplica",second="não se aplica";
    private String status="concluída";private boolean critical;
    private String expectedLabel(){return expected==null?"não se aplica":expected.toString();}
    private DiagnosticBatch(String command,ControlIdSdk sdk,LongPredicate allowed,BufferedReader input,PrintStream out,LongFunction<Optional<String>> database){
        this.command=command;this.sdk=sdk;this.allowed=allowed;this.input=input;this.out=out;this.database=database;
    }
    static boolean run(String command,Long suppliedId,ControlIdSdk sdk,LongPredicate allowed,BufferedReader input,PrintStream out,LongFunction<Optional<String>> database)throws IOException {
        if(!COMMANDS.contains(command))throw new IllegalArgumentException("Somente comandos de leitura podem formar uma bateria.");
        var batch=new DiagnosticBatch(command,sdk,allowed,input,out,database);batch.execute(suppliedId);return batch.critical;
    }
    private void execute(Long suppliedId)throws IOException {
        try {
            if(Set.of("IDENTIFICAR","COMPARAR","TESTAR_CAPTURA","TESTAR_DISTINTOS").contains(command))finger=selectFinger("Dedo da captura",null);
            if(command.equals("TESTAR_DISTINTOS"))second=selectFinger("Segundo dedo (distinto do primeiro)",finger);
            if(Set.of("IDENTIFICAR","COMPARAR","AUTOCOMPARAR").contains(command)) {
                if(suppliedId!=null && suppliedId>0 && allowed.test(suppliedId))expected=suppliedId;
                else expected=number("Informe o ID esperado/autorizado:",Long.MAX_VALUE,allowed);
            }
            total=(int)number("Número de execuções (inteiro positivo):",Integer.MAX_VALUE,id->true);
            out.printf("Resumo da bateria: comando=%s dedos DECLARADOS=%s / %s ID esperado=%s programadas=%d. A declaração não comprova o dedo apresentado.%n",command,finger,second,expectedLabel(),total);
            for(int n=1;n<=total;n++) {
                var attempt=new Attempt(n);
                out.printf("Comando=%s tentativa=%d/%d dedo DECLARADO=%s segundo=%s ID esperado=%s horário=%s%n",command,n,total,finger,second,expectedLabel(),java.time.OffsetDateTime.now());
                try { attempt.success=perform(attempt); }
                catch(Canceled e){event(attempt,"Etapa seguinte cancelada antes de acionar o SDK.");throw e;}
                catch(RuntimeException | LinkageError e){event(attempt,"Etapa sem retorno confirmado; tipo="+e.getClass().getSimpleName());throw e;}
                finally {
                    attempt.duration=(System.nanoTime()-attempt.started)/1_000_000;
                    if(attempt.performed)results.add(attempt);
                }
                if(n==Integer.MAX_VALUE)break;
            }
        }catch(Canceled e){status="cancelada";}
        catch(LinkageError | RuntimeException e){
            status="interrompida por erro crítico";critical=true;out.println("Estado nativo/comunicação não confirmado. Sem reinicialização, restauração ou recuperação automática.");
        }catch(IOException e){status="interrompida por erro crítico";critical=true;throw e;}
        finally {state=State.CONSOLIDANDO;summary();state=critical?State.ERRO_CRITICO:State.MENU;}
    }
    private String line(String prompt)throws IOException {
        out.println(prompt);String value=input.readLine();if(value==null || value.equals("SAIR"))throw new Canceled();return value;
    }
    private long number(String prompt,long max,LongPredicate valid)throws IOException {
        if(state!=State.CONFIGURANDO)throw new Critical();
        for(;;) {
            String value=line(prompt);
            try { if(value.matches("[0-9]+")){long n=Long.parseLong(value);if(n>0 && n<=max && valid.test(n))return n;} }
            catch(NumberFormatException ignored){ }
            out.println("Entrada inválida. Informe um inteiro positivo válido e autorizado; SAIR cancela a bateria.");
        }
    }
    private String selectFinger(String prompt,String different)throws IOException {
        out.println(prompt+":");for(int n=0;n<FINGERS.size();n++)out.printf("%d. %s%n",n+1,FINGERS.get(n));
        for(;;) {
            int n=(int)number("Selecione o número do dedo (1 a 10):",10,id->true);
            String result=FINGERS.get(n-1);if(!result.equals(different))return result;
            out.println("Escolha outro dedo para o controle negativo; os dois números devem ser distintos.");
        }
    }
    private void ready(String declared)throws IOException {
        if(state!=State.EXECUTANDO)throw new Critical();
        state=State.AGUARDANDO_CAPTURA;
        out.printf("Retire o dedo do sensor. Prepare '%s'. Pressione Enter com o sensor livre; SAIR cancela a bateria.%n",declared);
        for(;;) {
            String value=input.readLine();if(value==null || value.equals("SAIR"))throw new Canceled();
            if(value.isEmpty())break;out.println(INVALID);
        }
        state=State.CAPTURANDO;out.printf("APRESENTE AGORA '%s'. Aguarde retorno ou timeout natural; não pressione Enter durante a captura.%n",declared);
    }
    private void event(Attempt a,String value){a.events.add(value);out.println(value);}
    private void code(Attempt a,String operation,RetCode code){
        event(a,operation+": "+code);
        if(code==null || !Set.of(SUCCESS,WARNING_NO_IDS_ON_DEVICE,ERROR_CAPTURE_TIMEOUT,ERROR_CAPTURE_CANCELED,ERROR_CAPTURE,ERROR_NO_FINGER_DETECTED,ERROR_MATCHING,ERROR_NOT_IDENTIFIED,ERROR_NO_TEMPLATE_WITH_ID,ERROR_MERGING).contains(code))throw new Critical();
    }
    private String reference(Attempt a){
        a.performed=true;var t=sdk.template(expected);code(a,"GetTemplate ID="+expected,t==null?null:t.getRetCode());
        if(t==null || t.getRetCode()!=SUCCESS || !describe(a,"Template extraído",t.getTemplate())) {
            event(a,"Template extraído: template ausente ou indisponível; comparações dependentes não executadas.");return null;
        }
        return t.getTemplate();
    }
    private String capture(Attempt a,String declared)throws IOException {
        ready(declared);a.performed=true;
        Template t;
        try {t=sdk.captureTemplate();}catch(RuntimeException | LinkageError e){a.invalid++;throw e;}
        finally {state=State.EXECUTANDO;}
        boolean valid=t!=null && t.getRetCode()==SUCCESS && t.getTemplate()!=null && !t.getTemplate().isBlank();
        if(!valid)a.invalid++;
        if(!valid)event(a,"Captura inválida; comparações dependentes não executadas.");
        code(a,"CaptureImageAndTemplate dedo DECLARADO="+declared,t==null?null:t.getRetCode());
        if(!valid)return null;
        if(t.getQuality()>=0 && t.getQuality()<=100)a.qualities.add(t.getQuality());
        event(a,"qualidade="+t.getQuality());describe(a,"Amostra",t.getTemplate());return t.getTemplate();
    }
    private boolean match(Attempt a,String first,String other,String label,boolean negative){
        var m=sdk.matchTemplates(first,other);code(a,"MatchTemplates "+label,m==null?null:m.getRetCode());
        if(m.getRetCode()==SUCCESS)a.scores.add(m.getScore());
        event(a,"score="+m.getScore()+" mediçãoEfetiva="+(m.getRetCode()==SUCCESS)+" sucessoNativo="+(m.getRetCode()==SUCCESS));
        return negative?m.getRetCode()==ERROR_MATCHING:m.getRetCode()==SUCCESS;
    }
    private boolean matchId(Attempt a,String sample){
        var m=sdk.matchTemplateById(expected,sample);code(a,"MatchTemplateByID ID="+expected,m==null?null:m.getRetCode());
        if(m.getRetCode()==SUCCESS)a.scores.add(m.getScore());event(a,"score="+m.getScore()+" mediçãoEfetiva="+(m.getRetCode()==SUCCESS));return m.getRetCode()==SUCCESS;
    }
    private boolean perform(Attempt a)throws IOException {
        state=State.EXECUTANDO;
        if(command.equals("IDENTIFICAR")) {
            ready(finger);a.performed=true;IdentifyResult r;
            try {r=sdk.identify();}catch(RuntimeException | LinkageError e){a.invalid++;throw e;}
            finally {state=State.EXECUTANDO;}
            if(r==null || (r.getRetCode()!=SUCCESS && r.getRetCode()!=ERROR_NOT_IDENTIFIED))a.invalid++;
            code(a,"CaptureAndIdentify",r==null?null:r.getRetCode());
            if(r.getRetCode()==SUCCESS){a.scores.add(r.getScore());if(r.getQuality()>=0 && r.getQuality()<=100)a.qualities.add(r.getQuality());if(r.getId()!=expected)a.wrongIds.add(r.getId());}
            event(a,"ID="+r.getId()+" ID esperado="+expected+" score="+r.getScore()+" qualidade="+r.getQuality()+" mediçãoEfetiva="+(r.getRetCode()==SUCCESS));
            return r.getRetCode()==SUCCESS && r.getId()==expected;
        }
        if(command.equals("INVENTARIO")) {
            a.performed=true;var r=sdk.templateIds();code(a,"GetTemplateIDs",r==null?null:r.getRetCode());
            if(r.getRetCode()==WARNING_NO_IDS_ON_DEVICE)return true;
            if(r.getRetCode()!=SUCCESS || r.getIDs()==null)throw new Critical();boolean ok=true;
            for(long id:r.getIDs()) {
                event(a,"ID existente="+id+" consulta autorizada="+allowed.test(id));
                if(allowed.test(id)) {
                    var t=sdk.template(id);code(a,"GetTemplate ID="+id,t==null?null:t.getRetCode());
                    boolean valid=t!=null && t.getRetCode()==SUCCESS && t.getTemplate()!=null && !t.getTemplate().isBlank();
                    if(valid)event(a,"ID="+id+" SHA-256="+TemplateCipher.hash(t.getTemplate()));else ok=false;
                }
            }
            return ok;
        }
        if(command.equals("AUTOCOMPARAR")) {
            String ref=reference(a);if(ref==null)return false;
            boolean ok=match(a,ref,ref,"extraído versus ele mesmo ID="+expected,false);
            ok=matchId(a,ref)&ok;
            var db=database.apply(expected);
            if(db.isPresent()) {
                boolean present=describe(a,"Template SQLite",db.get());event(a,"igualdade exata="+ref.equals(db.get()));
                if(present)ok=match(a,ref,db.get(),"extraído versus SQLite ID="+expected,false)&ok;else ok=false;
            }
            else event(a,"Cópia SQLite ID="+expected+": AUSENTE/não se aplica");
            return ok;
        }
        if(command.equals("COMPARAR")) {
            String sample=capture(a,finger);if(sample==null)return false;
            String ref=reference(a);if(ref==null)return false;
            boolean ok=match(a,sample,ref,"captura versus extraído",false);ok=matchId(a,sample)&ok;
            var db=database.apply(expected);
            if(db.isPresent()) {if(describe(a,"Template SQLite",db.get()))ok=match(a,sample,db.get(),"captura versus SQLite",false)&ok;else ok=false;}
            return ok;
        }
        String first=capture(a,finger);if(first==null)return false;
        boolean negative=command.equals("TESTAR_DISTINTOS"),ok=true;
        if(!negative)ok=match(a,first,first,"primeira captura versus ela mesma",false);
        String next=capture(a,negative?second:finger);if(next==null)return false;
        ok=match(a,first,next,negative?"controle negativo":"primeira versus segunda captura",negative)&ok;
        if(!negative)ok=match(a,next,next,"segunda captura versus ela mesma",false)&ok;
        event(a,"sucessoExperimental="+ok+" rejeiçãoEsperada="+negative);return ok;
    }
    private boolean describe(Attempt a,String label,String value){
        if(value==null || value.isBlank()){event(a,label+": template ausente; tamanhoCaracteres=0");return false;}
        String base64="INVÁLIDA";int decoded=0;
        try {byte[] bytes=Base64.getDecoder().decode(value);decoded=bytes.length;Arrays.fill(bytes,(byte)0);base64="VÁLIDA";}catch(IllegalArgumentException ignored){ }
        event(a,label+": tamanhoCaracteres="+value.length()+" Base64="+base64+" tamanhoDecodificadoBytes="+decoded);
        if(base64.equals("INVÁLIDA"))event(a,"Representação enviada sem correção; conteúdo não exibido.");return true;
    }
    private void summary(){
        long successes=results.stream().filter(a->a.success).count();
        String rate=results.isEmpty()?"N/A":String.format(Locale.ROOT,"%.2f%%",100.0*successes/results.size());
        out.printf("CONSOLIDADO comando=%s dedos DECLARADOS=%s / %s ID esperado=%s programadas=%d realizadas=%d sucessos=%d falhas=%d capturas inválidas=%d não realizadas=%d taxa=%d/%d (%s) duraçãoMs=%d situação=%s%n",command,finger,second,expectedLabel(),total,results.size(),successes,results.size()-successes,results.stream().mapToInt(a->a.invalid).sum(),total-results.size(),successes,results.size(),rate,(System.nanoTime()-started)/1_000_000,status);
        stats("Scores de correspondências nativas SUCCESS",results.stream().flatMap(a->a.scores.stream()).mapToInt(Integer::intValue).summaryStatistics());
        stats("Qualidade de capturas válidas",results.stream().flatMap(a->a.qualities.stream()).mapToInt(Integer::intValue).summaryStatistics());
        out.println("IDs incorretamente identificados="+results.stream().flatMap(a->a.wrongIds.stream()).toList());
        for(var a:results)out.printf("INDIVIDUAL comando=%s tentativa=%d/%d dedos DECLARADOS=%s / %s ID esperado=%s sucessoExperimental=%s capturasInválidas=%d duraçãoMs=%d eventos=%s%n",command,a.number,total,finger,second,expectedLabel(),a.success,a.invalid,a.duration,a.events);
    }
    private void stats(String label,IntSummaryStatistics values){
        out.printf(Locale.ROOT,"%s: n=%d mínimo=%s máximo=%s média=%s%n",label,values.getCount(),values.getCount()==0?"N/A":values.getMin(),values.getCount()==0?"N/A":values.getMax(),values.getCount()==0?"N/A":String.format(Locale.ROOT,"%.2f",values.getAverage()));
    }
}
