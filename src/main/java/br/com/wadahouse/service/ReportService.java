package br.com.wadahouse.service;

import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.util.JRLoader;
import java.time.*;
import java.util.*;

/** Trusted bundled template, immutable prepared data, no SQL and no automatic files. */
public final class ReportService {
    public record RecoveryDocument(String academy,String account,String code,Instant issuedAt,ZoneId zone){
        public RecoveryDocument{Objects.requireNonNull(academy);Objects.requireNonNull(account);Objects.requireNonNull(code);Objects.requireNonNull(issuedAt);Objects.requireNonNull(zone);}
        @Override public String toString(){return "[documento confidencial de recuperação]";}
    }
    private static final class Template {
        static final JasperReport REPORT=load();
        private static JasperReport load(){
            try(var compiled=ReportService.class.getResourceAsStream("/reports/access-recovery.jasper")){
                if(compiled!=null)return (JasperReport)JRLoader.loadObject(compiled);
                try(var source=ReportService.class.getResourceAsStream("/reports/access-recovery.jrxml")){
                    if(source==null)throw new IllegalStateException("Modelo de impressão indisponível.");
                    return JasperCompileManager.compileReport(source);
                }
            }catch(Exception e){throw new IllegalStateException("Não foi possível carregar o modelo de impressão.",e);}
        }
    }
    public JasperPrint fill(RecoveryDocument data){
        try{return JasperFillManager.fillReport(Template.REPORT,new HashMap<>(Map.of("ACADEMY",data.academy(),"ACCOUNT",data.account(),"CODE",data.code(),"ISSUED",java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm",Locale.forLanguageTag("pt-BR")).withZone(data.zone()).format(data.issuedAt())+" ("+data.zone().getId()+")")),new JREmptyDataSource());}
        catch(JRException e){throw new IllegalStateException("Não foi possível preparar o documento. Tente novamente.",e);}
    }
    public byte[] pdf(RecoveryDocument data){try{return JasperExportManager.exportReportToPdf(fill(data));}catch(JRException e){throw new IllegalStateException("Não foi possível gerar o PDF. Tente novamente.",e);}}
    public boolean print(RecoveryDocument data){try{return JasperPrintManager.printReport(fill(data),true);}catch(JRException e){throw new IllegalStateException("Não foi possível imprimir. Verifique a impressora ou exporte o PDF.",e);}}
    /** Maven only; templates are compiled with exactly the runtime library. */
    public static void main(String[] paths)throws JRException{JasperCompileManager.compileReportToFile(paths[0],paths[1]);}
}
