package br.com.wadahouse;

import com.sun.jna.*;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import static org.assertj.core.api.Assertions.*;

/** Checks the icons actually received by Win32, beyond Stage.getIcons(). */
final class WindowsWindowIconAssertions {
    interface User32 extends StdCallLibrary {
        Pointer FindWindowW(WString className,WString title);
        Pointer SendMessageW(Pointer window,int message,Pointer wParam,Pointer lParam);
        boolean DrawIconEx(Pointer dc,int x,int y,Pointer icon,int width,int height,int step,Pointer brush,int flags);
    }
    interface Gdi32 extends StdCallLibrary {
        Pointer CreateCompatibleDC(Pointer dc);
        Pointer CreateDIBSection(Pointer dc,Pointer info,int usage,PointerByReference bits,Pointer section,int offset);
        Pointer SelectObject(Pointer dc,Pointer object);
        boolean DeleteObject(Pointer object);
        boolean DeleteDC(Pointer dc);
    }
    static void assertNativeColor(Stage stage,Color expected){
        assertNativeColor(stage,expected,16,16);
    }
    static void assertNativeColor(Stage stage,Color expected,int x,int y){
        if(!System.getProperty("os.name").startsWith("Windows"))return;
        var user=(User32)Native.loadLibrary("user32",User32.class);
        var gdi=(Gdi32)Native.loadLibrary("gdi32",Gdi32.class);
        String title=stage.getTitle();
        stage.setTitle("WadaHouse icon regression "+System.identityHashCode(stage));
        try {
            Pointer window=user.FindWindowW(null,new WString(stage.getTitle()));
            assertThat(window).as("Janela Win32").isNotNull();
            for(int kind:new int[]{0,1}){
                Pointer icon=user.SendMessageW(window,0x007f,Pointer.createConstant(kind),null); // WM_GETICON: small / big
                assertThat(icon).as("Ícone nativo %s",kind).isNotNull();
                var info=new Memory(44);info.clear();info.setInt(0,40);info.setInt(4,32);info.setInt(8,-32);info.setShort(12,(short)1);info.setShort(14,(short)32);
                Pointer dc=gdi.CreateCompatibleDC(null);var bits=new PointerByReference();
                Pointer bitmap=gdi.CreateDIBSection(dc,info,0,bits,null,0);
                assertThat(bitmap).isNotNull();Pointer previous=gdi.SelectObject(dc,bitmap);
                try {
                    bits.getValue().clear(32*32*4);
                    assertThat(user.DrawIconEx(dc,0,0,icon,32,32,0,null,3)).isTrue();
                    int pixel=bits.getValue().getInt((y*32+x)*4);
                    assertThat((pixel>>16)&255).as("Vermelho do ícone Win32").isCloseTo((int)Math.round(expected.getRed()*255),within(2));
                    assertThat((pixel>>8)&255).as("Verde do ícone Win32").isCloseTo((int)Math.round(expected.getGreen()*255),within(2));
                    assertThat(pixel&255).as("Azul do ícone Win32").isCloseTo((int)Math.round(expected.getBlue()*255),within(2));
                } finally {gdi.SelectObject(dc,previous);gdi.DeleteObject(bitmap);gdi.DeleteDC(dc);}
            }
        } finally {stage.setTitle(title);}
    }
}
