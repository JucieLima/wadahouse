package br.com.wadahouse.controller;
import javafx.fxml.FXML;
import javafx.scene.control.*;
public final class AttendanceJustificationController {
    @FXML private Label student,lesson,message;
    @FXML private TextArea reason;
    @FXML private ButtonType apply;
    ButtonType apply(){return apply;}
    private final String studentName,lessonName,initial;
    AttendanceJustificationController(String student,String lesson,String initial){studentName=student;lessonName=lesson;this.initial=initial;}
    @FXML private void initialize(){student.setText(studentName);lesson.setText(lessonName);reason.setText(initial);}
    String text(){return reason.getText().strip();}
    void error(){message.setText("Informe uma justificativa de até 2000 caracteres.");reason.requestFocus();}
}
