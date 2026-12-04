package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import java.util.*;
import br.com.wadahouse.service.biometric.TemplateCipher;
import static CIDBio.RetCode.*;

/** Read-only commands shared by all explicitly selected Java variants. No SQLite or evidence vault. */
final class ReadOnlySdkExperiment {
    private record Context(long expected,String finger) { }
    private static final class InputError extends RuntimeException {
        InputError(String message){super(message);}
    }
    private ReadOnlySdkExperiment(){ }
    static void run(ControlIdSdk sdk,String port,BufferedReader input,PrintStream out)throws IOException {
        out.println("Diagnóstico somente leitura. Não há cadastro, exclusão, restauração ou alteração de parâmetros.");
        out.println("Informe os IDs cuja consulta de templates está autorizada, separados por vírgula (Enter: nenhum):");
        String authorization=input.readLine();if(authorization==null)return;
        Set<Long> allowed=parseIds(authorization);
        out.println("IDs autorizados pelo operador="+allowed+". Esta declaração não comprova titularidade.");
        RetCode code=sdk.setSerialPort(port);out.println("SetSerialCommPort: "+code);
        if(code!=SUCCESS)throw new IOException("Porta não configurada; sessão não iniciada.");
        code=sdk.initialize();out.println("Init: "+code);
        if(code!=SUCCESS)throw new IOException("Inicialização não confirmada; sessão não adotada nem encerrada.");
        try {
            var info=sdk.information();out.printf("GetDeviceInfo: %s modelo=%s firmware=%s série=%s%n",info.getRetCode(),info.getModel(),info.getVersion(),info.getSerialNumber());
            if(info.getRetCode()!=SUCCESS)throw new IOException("Identidade do dispositivo não confirmada. Encerre e confira a comunicação.");
            for(var parameter:ConfigParam.values()) {
                var value=sdk.getParameter(parameter);out.printf("GetParameter %s: %s valor=%s%n",parameter,value.getRetCode(),value.getValue());
            }
            out.println("Comandos: CONTEXTO <ID esperado> <dedo declarado>, INVENTARIO, AUTOCOMPARAR, COMPARAR, IDENTIFICAR, TESTAR_CAPTURA, TESTAR_DISTINTOS, SAIR.");
            Context context=null;
            for(String line;(line=input.readLine())!=null;) {
                if(line.equals("SAIR"))break;
                try {
                    if(line.startsWith("CONTEXTO ")) {
                        var parts=line.split("\\s+",3);
                        if(parts.length!=3 || parts[2].isBlank())throw new InputError("Use CONTEXTO <ID positivo> <dedo>, por exemplo CONTEXTO 900001 indicador direito.");
                        long id;
                        try { id=Long.parseLong(parts[1]); }catch(NumberFormatException e){throw new InputError("Informe um ID numérico positivo autorizado.");}
                        if(!allowed.contains(id))throw new InputError("ID esperado não está na lista autorizada. Reinicie a sessão para mudar a autorização.");
                        context=new Context(id,parts[2]);out.printf("Contexto: dedo DECLARADO=%s ID esperado=%d. O software não verifica qual dedo será apresentado.%n",context.finger(),id);continue;
                    }
                    if(line.equals("INVENTARIO")) { inventory(sdk,allowed,out);continue; }
                    if(!Set.of("AUTOCOMPARAR","COMPARAR","IDENTIFICAR","TESTAR_CAPTURA","TESTAR_DISTINTOS").contains(line))throw new InputError("Comando inválido. Use os nomes exibidos ou SAIR.");
                    if(context==null)throw new InputError("Defina CONTEXTO <ID esperado> <dedo declarado> antes do teste.");
                    out.printf("Operação=%s horário=%s dedo DECLARADO=%s ID esperado=%d%n",line,java.time.OffsetDateTime.now(),context.finger(),context.expected());
                    switch(line) {
                        case "AUTOCOMPARAR" -> {
                            var reference=reference(sdk,context.expected(),out);
                            if(reference!=null) {
                                match(sdk,reference,reference,"extraído versus ele mesmo",out);
                                var m=sdk.matchTemplateById(context.expected(),reference);out.printf("MatchTemplateByID: %s score=%d%n",m.getRetCode(),m.getScore());
                            }
                        }
                        case "IDENTIFICAR" -> {
                            if(ready(input,out,context.finger(),context.expected())) {
                                var result=sdk.identify();
                                out.printf("CaptureAndIdentify: %s ID=%d score=%d qualidade=%d correspondeIDEsperado=%s dedo DECLARADO=%s ID esperado=%d%n",result.getRetCode(),result.getId(),result.getScore(),result.getQuality(),result.getRetCode()==SUCCESS && result.getId()==context.expected(),context.finger(),context.expected());
                            }
                        }
                        case "COMPARAR" -> {
                            var reference=reference(sdk,context.expected(),out);
                            if(reference!=null && ready(input,out,context.finger(),context.expected())) {
                                String sample=capture(sdk,out,context.finger(),context.expected());
                                if(sample!=null) {
                                    match(sdk,sample,reference,"captura versus extraído",out);
                                    var m=sdk.matchTemplateById(context.expected(),sample);out.printf("MatchTemplateByID: %s score=%d%n",m.getRetCode(),m.getScore());
                                }
                            }
                        }
                        default -> {
                            if(ready(input,out,context.finger(),context.expected())) {
                                String first=capture(sdk,out,context.finger(),context.expected());
                                if(first!=null) {
                                    boolean negative=line.equals("TESTAR_DISTINTOS");String secondFinger=context.finger();
                                    if(negative) {
                                        out.println("Retire o primeiro dedo. Informe o nome de OUTRO dedo para o controle negativo (SAIR cancela):");
                                        secondFinger=input.readLine();
                                    }
                                    if(secondFinger!=null && !secondFinger.isBlank() && !secondFinger.equals("SAIR") && ready(input,out,secondFinger,context.expected())) {
                                        String second=capture(sdk,out,secondFinger,context.expected());
                                        if(second!=null)match(sdk,first,second,negative?"dedos DECLARADOS distintos; esperado não corresponder":"mesmo dedo DECLARADO; esperado corresponder",out);
                                    }else out.println("Segunda captura cancelada.");
                                }
                            }
                        }
                    }
                    out.printf("Operação %s encerrada. Retire o dedo. Amostras não persistidas; resultado não comprova qual dedo foi apresentado.%n",line);
                }catch(InputError e){out.println("Operação não concluída: "+e.getMessage());}
                catch(RuntimeException e){out.println("Operação não concluída. Confira o comando e a comunicação ("+e.getClass().getSimpleName()+").");}
            }
        }finally {
            var terminated=sdk.terminate();out.println("Terminate: "+terminated);
            if(terminated!=SUCCESS)throw new IOException("Encerramento nativo não confirmado. Não inicie outra sessão sem conferir.");
        }
    }
    static Set<Long> parseIds(String text) {
        Set<Long> result=new TreeSet<>();if(text.isBlank())return result;
        for(String item:text.split(",",-1)) {
            long id;
            try { id=Long.parseLong(item.strip()); }
            catch(NumberFormatException e){throw new IllegalArgumentException("Informe IDs numéricos positivos autorizados, separados por vírgula; Enter autoriza nenhum.");}
            if(id<=0)throw new IllegalArgumentException("Informe somente IDs positivos autorizados.");result.add(id);
        }
        return result;
    }
    private static boolean ready(BufferedReader input,PrintStream out,String finger,long expected)throws IOException {
        out.printf("Retire o dedo do sensor. Prepare o dedo DECLARADO '%s'. ID esperado=%d (referência da sessão).%n",finger,expected);
        out.println("Com o sensor livre, pressione Enter para armar; SAIR cancela esta operação. Só apresente o dedo após a próxima orientação.");
        String confirmation=input.readLine();
        if(confirmation==null || !confirmation.isEmpty()){out.println("Captura cancelada antes de acionar o leitor.");return false;}
        out.printf("APRESENTE AGORA '%s'. Aguarde o retorno ou timeout natural; não pressione Enter durante a captura.%n",finger);return true;
    }
    private static String capture(ControlIdSdk sdk,PrintStream out,String finger,long expected) {
        var result=sdk.captureTemplate();out.printf("CaptureImageAndTemplate retorno EXTERNO preservado=%s qualidade=%d dedo DECLARADO=%s ID esperado=%d%n",result.getRetCode(),result.getQuality(),finger,expected);
        if(result.getRetCode()!=SUCCESS || result.getTemplate()==null || result.getTemplate().isBlank()) {
            out.println("Captura sem amostra utilizável; comparações dependentes não executadas.");return null;
        }
        out.printf("Amostra em memória: caracteres=%d SHA-256=%s%n",result.getTemplate().length(),TemplateCipher.hash(result.getTemplate()));
        return result.getTemplate();
    }
    private static String reference(ControlIdSdk sdk,long id,PrintStream out) {
        var result=sdk.template(id);out.printf("GetTemplate ID=%d: %s%n",id,result.getRetCode());
        if(result.getRetCode()!=SUCCESS || result.getTemplate()==null || result.getTemplate().isBlank()) {out.println("Template autorizado indisponível; comparação não executada.");return null;}
        return result.getTemplate();
    }
    private static void inventory(ControlIdSdk sdk,Set<Long> allowed,PrintStream out) {
        var ids=sdk.templateIds();out.println("GetTemplateIDs: "+ids.getRetCode());
        if(ids.getRetCode()==SUCCESS && ids.getIDs()!=null)for(long id:ids.getIDs()) {
            out.printf("ID existente=%d consulta de template autorizada=%s%n",id,allowed.contains(id));
            if(allowed.contains(id)) {
                String value=reference(sdk,id,out);
                if(value!=null)out.printf("ID=%d caracteres=%d SHA-256=%s%n",id,value.length(),TemplateCipher.hash(value));
            }
        }
    }
    private static void match(ControlIdSdk sdk,String first,String second,String label,PrintStream out) {
        var match=sdk.matchTemplates(first,second);out.printf("MatchTemplates %s: %s score=%d%n",label,match.getRetCode(),match.getScore());
    }
}
