package br.com.wadahouse.service;

import CIDBio.CIDBio;
import CIDBio.DeviceInfo;
import CIDBio.RetCode;

public class TesteIDBio {

    public static void main(String[] args) {

        System.out.println("=== DIAGNOSTICO CONTROL iD ===");

        RetCode portResult = CIDBio.SetSerialCommPort("COM5");

        System.out.println("Porta COM5: " + portResult);

        if (portResult != RetCode.SUCCESS) {
            System.err.println(
                    CIDBio.GetErrorMessage(portResult)
            );
            return;
        }

        RetCode initResult = CIDBio.Init();

        System.out.println("Inicializacao: " + initResult);

        if (initResult != RetCode.SUCCESS) {
            System.err.println(
                    CIDBio.GetErrorMessage(initResult)
            );
            return;
        }

        try {
            CIDBio device = new CIDBio();

            DeviceInfo info = device.GetDeviceInfo();

            System.out.println("\n=== INFORMACOES ===");
            System.out.println("Resultado: " + info.getRetCode());

            if (info.getRetCode() == RetCode.SUCCESS) {
                System.out.println("Modelo: " + info.getModel());
                System.out.println("Firmware: " + info.getVersion());
                System.out.println(
                        "Numero de serie: " + info.getSerialNumber()
                );
            } else {
                System.err.println(
                        CIDBio.GetErrorMessage(info.getRetCode())
                );
            }

        } finally {
            RetCode result = CIDBio.Terminate();
            System.out.println("\nEncerramento: " + result);
        }
    }
}