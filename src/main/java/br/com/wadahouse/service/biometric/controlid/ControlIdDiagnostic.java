package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.service.biometric.BiometricReader;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Explicit console diagnostic, without Spring, SQLite, or access-control services. */
public final class ControlIdDiagnostic {
    private ControlIdDiagnostic() { }

    public static void main(String[] args) throws IOException {
        DiagnosticConsole.configureUtf8();
        if(args.length>0 && "--buzzer-console".equals(args[0])){
            runBuzzerConsole(new NativeControlIdSdk(),args.length>1?args[1]:"COM5",
                new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8)),System.out);
            return;
        }
        if(args.length>0 && "--backup-export".equals(args[0])){
            exportBackup(new NativeControlIdSdk(),args.length>1?args[1]:"COM5",System.out);
            return;
        }
        if(args.length>0 && "--read-only".equals(args[0])){
            runReadOnly(new NativeControlIdSdk(),args.length>1?args[1]:"COM5",
                new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8)),System.out);
            return;
        }
        String port = args.length == 0 ? System.getenv().getOrDefault("WADAHOUSE_BIOMETRIC_PORT", "COM5") : args[0];
        try (var reader = new ControlIdBiometricReader(port)) {
            run(reader, new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)), System.out);
        }
    }

    /** Independent explicit operator session. No automatic buzzer query, write or restoration. */
    static void runBuzzerConsole(ControlIdSdk delegate,String port,BufferedReader input,PrintStream output)throws IOException {
        var sdk=new BuzzerPolicySdk(delegate,BuzzerMode.MANAGED);
        output.println("Console independente de bipe: MANAGED somente por comando explícito. Feche o WadaHouse e outros programas do leitor.");
        output.println("Nenhuma consulta, alteração ou restauração automática do bipe. Use BUZZER_STATUS, BUZZER_ON, BUZZER_OFF ou SAIR.");
        var serial=sdk.setSerialPort(port);output.println("SetSerialCommPort: "+serial);
        if(serial!=CIDBio.RetCode.SUCCESS)return;
        var initialized=sdk.initialize();output.println("Init: "+initialized);
        if(initialized!=CIDBio.RetCode.SUCCESS)return;
        try {
            for(String command;(command=input.readLine())!=null;){
                if(command.equals("SAIR"))break;
                String desired=switch(command){case "BUZZER_ON" -> "1";case "BUZZER_OFF" -> "0";default -> null;};
                if(desired==null && !command.equals("BUZZER_STATUS")){
                    output.println("Use BUZZER_STATUS, BUZZER_ON, BUZZER_OFF ou SAIR.");continue;
                }
                try {
                    CIDBio.RetCode written=null;
                    if(desired!=null){
                        written=sdk.setBuzzer(desired);
                        output.printf("%s dataHora=%s solicitado=%s retCode=%s%n",command,java.time.OffsetDateTime.now(),desired,written);
                    }
                    var value=sdk.getBuzzer();
                    boolean valid=value!=null && value.getRetCode()==CIDBio.RetCode.SUCCESS
                        && ("0".equals(value.getValue()) || "1".equals(value.getValue()));
                    output.printf("BUZZER_STATUS dataHora=%s retCode=%s valor=%s%n",java.time.OffsetDateTime.now(),
                        value==null?null:value.getRetCode(),value==null?null:value.getValue());
                    if(desired!=null){
                        boolean confirmed=written==CIDBio.RetCode.SUCCESS && valid && desired.equals(value.getValue());
                        output.println(confirmed?"Alteração confirmada por leitura.":"Alteração não confirmada. Confira a comunicação e consulte BUZZER_STATUS; não há repetição automática.");
                    }else if(!valid)output.println("Não foi possível consultar um estado válido. Confira a comunicação com o leitor.");
                }catch(RuntimeException | LinkageError failure){
                    output.println("Operação de bipe não confirmada ("+failure.getClass().getSimpleName()+"). Confira a comunicação e consulte BUZZER_STATUS antes de prosseguir.");
                }
            }
        }finally{output.println("Terminate: "+sdk.terminate());}
    }

    /** Binary pipe exclusively for BackupTemplates.ps1. Never use this mode in a console/log. */
    static void exportBackup(ControlIdSdk sdk,String port,java.io.OutputStream destination)throws IOException {
        if(sdk.setSerialPort(port)!=CIDBio.RetCode.SUCCESS || sdk.initialize()!=CIDBio.RetCode.SUCCESS)
            throw new IOException("Não foi possível iniciar o backup; libere o leitor.");
        byte[] bytes=null;
        try(var memory=new java.io.ByteArrayOutputStream();var data=new java.io.DataOutputStream(memory)){
            var info=sdk.information();var format=sdk.getParameter(CIDBio.ConfigParam.TEMPLATE_FORMAT);var ids=sdk.templateIds();
            if(info.getRetCode()!=CIDBio.RetCode.SUCCESS || format.getRetCode()!=CIDBio.RetCode.SUCCESS || !"ICS".equals(format.getValue())
                    || ids.getRetCode()!=CIDBio.RetCode.SUCCESS || ids.getIDs()==null)throw new IOException("Backup exige leitura íntegra dos IDs e formato ICS.");
            data.writeUTF("WADAHOUSE-CIDBIO-ICS-1");data.writeUTF(info.getSerialNumber());data.writeInt(ids.getIDs().length);
            for(long id:ids.getIDs()){
                var value=sdk.template(id);var second=sdk.template(id);
                if(value.getRetCode()!=CIDBio.RetCode.SUCCESS || second.getRetCode()!=CIDBio.RetCode.SUCCESS || value.getTemplate()==null
                        || value.getTemplate().isBlank() || !value.getTemplate().equals(second.getTemplate()))throw new IOException("Backup não confirmado; nenhum arquivo válido gerado.");
                data.writeLong(id);data.writeUTF(value.getTemplate());
            }
            var after=sdk.templateIds();
            if(after.getRetCode()!=CIDBio.RetCode.SUCCESS || !java.util.Arrays.equals(ids.getIDs(),after.getIDs()))throw new IOException("IDs mudaram durante backup.");
            data.flush();bytes=memory.toByteArray();
        }finally{
            if(sdk.terminate()!=CIDBio.RetCode.SUCCESS){if(bytes!=null)java.util.Arrays.fill(bytes,(byte)0);throw new IOException("Encerramento do backup não confirmado.");}
        }
        try{destination.write(bytes);destination.flush();}finally{java.util.Arrays.fill(bytes,(byte)0);}
    }

    /** Raw SDK comparison path: no parameter writes, enrollment, cancellation or database access. */
    static void runReadOnly(ControlIdSdk delegate,String port,BufferedReader input,PrintStream output)throws IOException {
        var sdk=new BuzzerPolicySdk(delegate,BuzzerMode.PASSIVE);
        output.println("Diagnóstico somente leitura. Feche outros programas que utilizam o leitor.");
        var serial=sdk.setSerialPort(port);output.println("SetSerialCommPort: "+serial);
        if(serial!=CIDBio.RetCode.SUCCESS)return;
        var initialized=sdk.initialize();output.println("Init: "+initialized);
        if(initialized!=CIDBio.RetCode.SUCCESS)return; // Never adopt/terminate another session.
        try {
            var info=sdk.information();
            output.printf("GetDeviceInfo: %s modelo=%s firmware=%s%n",info.getRetCode(),info.getModel(),info.getVersion());
            for(var parameter:CIDBio.ConfigParam.values()){
                var value=sdk.getParameter(parameter);
                output.printf("GetParameter %s: %s valor=%s%n",parameter,value.getRetCode(),value.getValue());
            }
            var ids=sdk.templateIds();output.println("GetTemplateIDs: "+ids.getRetCode());
            if(ids.getRetCode()==CIDBio.RetCode.SUCCESS && ids.getIDs()!=null){
                output.println("IDs existentes: "+java.util.Arrays.toString(ids.getIDs()));
                for(long id:ids.getIDs()){
                    var template=sdk.template(id);
                    output.printf("GetTemplate id=%d: %s caracteres=%d%n",id,template.getRetCode(),template.getTemplate()==null?0:template.getTemplate().length());
                    // Official comparison, in memory only. A self match checks decodability, not ownership.
                    if(template.getRetCode()==CIDBio.RetCode.SUCCESS && template.getTemplate()!=null && !template.getTemplate().isBlank()){
                        var match=sdk.matchTemplates(template.getTemplate(),template.getTemplate());
                        output.printf("MatchTemplates id=%d consigo mesmo: %s score=%d%n",id,match.getRetCode(),match.getScore());
                    }
                }
            }
            output.println("Leitura de template não comprova integridade nem reconhecimento. Conteúdo biométrico não será exibido ou salvo.");
            output.println("Digite IDENTIFICAR (1:N), COMPARAR (amostra em memória versus templates) ou SAIR. Não há cadastro neste modo.");
            for(String command;(command=input.readLine())!=null;){
                if(command.equals("SAIR"))break;
                if(command.equals("COMPARAR")){
                    output.println("Apresente a digital agora. A amostra será usada apenas em memória, sem cadastro.");
                    var sample=sdk.captureTemplate();
                    output.printf("CaptureImageAndTemplate: %s quality=%d%n",sample.getRetCode(),sample.getQuality());
                    if(sample.getRetCode()==CIDBio.RetCode.SUCCESS && sample.getTemplate()!=null && !sample.getTemplate().isBlank()
                            && ids.getRetCode()==CIDBio.RetCode.SUCCESS && ids.getIDs()!=null){
                        for(long id:ids.getIDs()){
                            var stored=sdk.template(id);
                            if(stored.getRetCode()!=CIDBio.RetCode.SUCCESS || stored.getTemplate()==null || stored.getTemplate().isBlank()){
                                output.printf("GetTemplate id=%d: %s; comparação não executada%n",id,stored.getRetCode());continue;
                            }
                            var match=sdk.matchTemplates(stored.getTemplate(),sample.getTemplate());
                            output.printf("MatchTemplates amostra versus id=%d: %s score=%d%n",id,match.getRetCode(),match.getScore());
                        }
                    }
                    output.println("GetDeviceInfo após comparação: "+sdk.information().getRetCode());
                    continue;
                }
                if(!command.equals("IDENTIFICAR")){output.println("Use IDENTIFICAR ou SAIR.");continue;}
                output.println("Apresente a digital agora. Aguarde o timeout natural se não apresentar o dedo.");
                long start=System.nanoTime();var result=sdk.identify();
                output.printf("CaptureAndIdentify: %s id=%d score=%d quality=%d duraçãoMs=%d%n",
                    result.getRetCode(),result.getId(),result.getScore(),result.getQuality(),(System.nanoTime()-start)/1_000_000);
                output.println("GetDeviceInfo após captura: "+sdk.information().getRetCode());
            }
        }finally{output.println("Terminate: "+sdk.terminate());}
    }

    static void run(BiometricReader reader, BufferedReader input, PrintStream output) throws IOException {
        output.println("Diagnostico iDBio. Feche outros programas que utilizam o leitor.");
        await(reader.initialize());
        output.println("Inicializacao: SUCCESS");
        var info = await(reader.information());
        output.printf("Modelo: %s | Firmware: %s | Serie: %s%n", info.model(), info.firmware(), info.serialNumber());
        var ids = await(reader.templateIds());
        output.println("IDs existentes: " + new java.util.TreeSet<>(ids));
        output.println("ID numerico positivo de teste (Enter para pular cadastro):");
        String value = input.readLine();
        if (value != null && !value.isBlank()) {
            long id;
            try { id = Long.parseLong(value.trim()); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("ID numerico invalido."); }
            if (id <= 0) throw new IllegalArgumentException("Use um ID positivo independente de qualquer aluno.");
            if (ids.contains(id)) output.println("ID ocupado. Cadastro recusado.");
            else {
                output.println("Para gravar uma digital no equipamento, digite exatamente: CADASTRAR " + id);
                if (("CADASTRAR " + id).equals(input.readLine())) {
                    output.println("Use o MESMO DEDO nas tres capturas. Retire e reapresente entre as leituras, seguindo os sinais do leitor. Aguarde o resultado.");
                    if (Boolean.TRUE.equals(capture(reader, input, output, reader.enroll(id).thenApply(ignored -> true))))
                        output.println("Cadastro: SUCCESS");
                } else output.println("Cadastro nao autorizado; nenhuma digital gravada.");
            }
        }
        output.println("Digite IDENTIFICAR para uma captura 1:N, ou Enter para encerrar:");
        if ("IDENTIFICAR".equals(input.readLine())) {
            output.println("Apresente uma digital.");
            var result = capture(reader, input, output, reader.identify());
            if (result != null) output.println(result.isPresent() ? "ID identificado: " + result.getAsLong() : "Nao identificado.");
        }
        await(reader.closeAsync());
        output.println("Encerramento: SUCCESS");
    }

    private static <T> T capture(BiometricReader reader, BufferedReader input, PrintStream output,
                                  CompletableFuture<T> operation) throws IOException {
        output.println("Digite CANCELAR + Enter durante a captura, ou Enter ao concluir para continuar.");
        // SDK work is already on the reader worker; this console thread remains available for cancellation.
        String command = input.readLine();
        if ("CANCELAR".equals(command) || command == null) {
            try { await(reader.cancelCapture()); }
            catch (RuntimeException e) { output.println(e.getMessage()); }
        }
        try { return await(operation); }
        catch (RuntimeException e) { output.println(e.getMessage()); return null; }
    }

    private static <T> T await(CompletableFuture<T> future) {
        try { return future.join(); }
        catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            throw e;
        }
    }
}
