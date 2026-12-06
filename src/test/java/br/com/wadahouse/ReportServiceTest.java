package br.com.wadahouse;
import br.com.wadahouse.service.ReportService;
import java.time.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class ReportServiceTest {
 @Test void maximumNamesRemainCompleteAndDoNotOverlapText()throws Exception{
  String academy="W".repeat(150),account="W".repeat(150)+" (@"+"w".repeat(64)+")";
  var data=new ReportService.RecoveryDocument(academy,account,"ABCD-EFGH-JKLM-NPQR-STUV-WXYZ-2345-6789",Instant.EPOCH,ZoneId.of("America/Fortaleza"));var service=new ReportService();var print=service.fill(data);assertThat(print.getPages()).hasSize(1);
  var texts=print.getPages().getFirst().getElements().stream().filter(e->e instanceof net.sf.jasperreports.engine.JRPrintText).map(e->(net.sf.jasperreports.engine.JRPrintText)e).sorted(java.util.Comparator.comparingInt(net.sf.jasperreports.engine.JRPrintText::getY)).toList();
  for(int i=1;i<texts.size();i++)assertThat(texts.get(i-1).getY()+texts.get(i-1).getTextHeight()).isLessThanOrEqualTo((float)texts.get(i).getY());
  try(var reader=new com.lowagie.text.pdf.PdfReader(service.pdf(data))){String extracted=new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+","");assertThat(extracted).contains(academy,account.replaceAll("\\s+",""),data.code());}
 }
 @Test void bundledReportGeneratesOnePageWithFullCodeAccentsAndInstructions()throws Exception{
  var data=new ReportService.RecoveryDocument("Academia São João — Jiu-Jítsu","Administrador de teste (@admin.teste)","ABCD-EFGH-JKLM-NPQR-STUV-WXYZ-2345-6789",Instant.parse("2026-12-06T12:30:00Z"),ZoneId.of("America/Fortaleza"));
  var service=new ReportService();var report=service.fill(data);assertThat(report.getPages()).hasSize(1);
  for(var element:report.getPages().getFirst().getElements()){assertThat(element.getX()+element.getWidth()).isLessThanOrEqualTo(report.getPageWidth()-report.getRightMargin());assertThat(element.getY()+element.getHeight()).isLessThanOrEqualTo(report.getPageHeight()-report.getBottomMargin());}
  byte[] pdf=service.pdf(data);assertThat(new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
  try(var reader=new com.lowagie.text.pdf.PdfReader(pdf)){
   assertThat(reader.getNumberOfPages()).isEqualTo(1);String text=new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+"," ");
   assertThat(text).contains(data.code(),"São João","Jiu-Jítsu","06/12/2026 09:30","CONFIDENCIAL","Na tela de login","Não compartilhe");
  }
  if(Boolean.getBoolean("wadahouse.reportSample")){java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/report-preview"));java.nio.file.Files.write(java.nio.file.Path.of("target/report-preview/recovery-sample.pdf"),pdf);}
  assertThat(data.toString()).doesNotContain(data.code());
 }
}
