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

    /** Raw SDK comparison path: no parameter writes, enrollment, cancellation or database access. */
    static void runReadOnly(ControlIdSdk sdk,String port,BufferedReader input,PrintStream output)throws IOException {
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
