package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import java.util.*;
import static CIDBio.RetCode.*;

/** Read-only session. Batches never expose administrative operations or SQLite. */
final class ReadOnlySdkExperiment {
    private ReadOnlySdkExperiment(){ }
    static void run(ControlIdSdk sdk,String port,BufferedReader input,PrintStream out)throws IOException {
        out.println("Diagnóstico somente leitura. Informe os IDs cuja consulta de templates está autorizada, separados por vírgula (Enter: nenhum):");
        String authorization=input.readLine();if(authorization==null)return;
        Set<Long> allowed=parseIds(authorization);
        var code=sdk.setSerialPort(port);out.println("SetSerialCommPort: "+code);
        if(code!=SUCCESS)throw new IOException("Porta não configurada; sessão não iniciada.");
        code=sdk.initialize();out.println("Init: "+code);
        if(code!=SUCCESS)throw new IOException("Inicialização não confirmada; sessão não adotada nem encerrada.");
        try {
            var info=sdk.information();out.printf("GetDeviceInfo: %s modelo=%s firmware=%s série=%s%n",info.getRetCode(),info.getModel(),info.getVersion(),info.getSerialNumber());
            if(info.getRetCode()!=SUCCESS)throw new IOException("Identidade do dispositivo não confirmada. Confira a comunicação.");
            for(var parameter:ConfigParam.values()) {
                var value=sdk.getParameter(parameter);out.printf("GetParameter %s: %s valor=%s%n",parameter,value.getRetCode(),value.getValue());
                if(value.getRetCode()!=SUCCESS)throw new IOException("Consulta inicial não confirmada. Sem recuperação automática.");
            }
            out.println(DiagnosticBatch.MENU);
            for(String command;(command=input.readLine())!=null;) {
                if(command.equals("SAIR"))break;
                if(!DiagnosticBatch.COMMANDS.contains(command)) {
                    out.println(DiagnosticBatch.MENU);continue;
                }
                if(DiagnosticBatch.run(command,null,sdk,allowed::contains,input,out,id->Optional.empty()))break;
                out.println(DiagnosticBatch.MENU);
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
}
