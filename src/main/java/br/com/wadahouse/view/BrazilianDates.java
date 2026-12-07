package br.com.wadahouse.view;
import java.time.*;
import java.time.format.*;
import java.util.*;
import javafx.scene.control.DatePicker;
import javafx.util.StringConverter;
/** Presentation only. Civil dates and ISO/UTC storage are never timezone-shifted. */
public final class BrazilianDates {
 public static final Locale LOCALE=Locale.forLanguageTag("pt-BR");
 public static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd/MM/uuuu",LOCALE).withResolverStyle(ResolverStyle.STRICT);
 public static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm",LOCALE);
 private BrazilianDates(){}
 public static String date(LocalDate value){return value==null?"":DATE.format(value);}
 public static String time(LocalTime value){return value==null?"":TIME.format(value);}
 public static String instant(Instant value,ZoneId zone){return value==null?"":DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss",LOCALE).withZone(zone).format(value);}
 public static LocalDate parse(String text){try{return text==null||text.isBlank()?null:LocalDate.parse(text.strip(),DATE);}catch(DateTimeException e){throw new IllegalArgumentException("Informe uma data válida no formato dd/MM/aaaa.");}}
 public static LocalDate value(DatePicker picker){return parse(picker.getEditor().getText());}
 public static <T> void chronological(javafx.scene.control.TableColumn<T,String> column){
  column.setComparator(chronologicalOrder());
 }
 public static java.util.Comparator<String> chronologicalOrder(){return java.util.Comparator.comparing(BrazilianDates::sortValue,java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()));}
 private static LocalDateTime sortValue(String value){
  if(value==null||value.isBlank()||value.equals("—"))return null;
  try{if(value.length()<16)return LocalDate.parse(value,DATE).atStartOfDay();
   int length=value.length()>=19?19:16;return LocalDateTime.parse(value.substring(0,length),DateTimeFormatter.ofPattern(length==19?"dd/MM/uuuu HH:mm:ss":"dd/MM/uuuu HH:mm",LOCALE));}
  catch(DateTimeException e){throw new IllegalArgumentException("Data apresentada fora do padrão brasileiro.",e);}
 }
 public static void configure(DatePicker picker){
  Locale.setDefault(LOCALE);picker.setPromptText("dd/MM/aaaa");
  picker.setConverter(new StringConverter<>(){
   public String toString(LocalDate value){return date(value);}
   public LocalDate fromString(String text){try{var parsed=parse(text);picker.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("invalid"),false);return parsed;}
    catch(IllegalArgumentException e){picker.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("invalid"),true);LocalDate previous=picker.getValue();javafx.application.Platform.runLater(()->{if(Objects.equals(previous,picker.getValue())&&picker.getEditor().getText().equals(toString(previous)))picker.getEditor().setText(text);});return previous;}}
  });
  // The first query can run before a DatePickerSkin exists. Keep the editor and
  // programmatic values in sync without replacing manually typed invalid input.
  picker.getEditor().setText(date(picker.getValue()));
  picker.valueProperty().addListener((o,previous,current)->picker.getEditor().setText(date(current)));
 }
}
