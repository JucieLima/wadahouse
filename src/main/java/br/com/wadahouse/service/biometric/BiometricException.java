package br.com.wadahouse.service.biometric;

/** Contains only an operation and a return code, never a captured sample. */
public class BiometricException extends IllegalStateException {
    public enum Reason { NOT_INITIALIZED, CLOSED, BUSY, TIMEOUT, COMMUNICATION, UNAVAILABLE,
        CANCELED, ID_OCCUPIED, INVALID_ID, CAPTURE, NATIVE_LIBRARY, SDK_ERROR }
    private final Reason reason;
    private final String sdkCode;

    public BiometricException(Reason reason, String operation, String sdkCode) {
        super("Biometria: " + operation + " (" + reason + ", " + sdkCode + ").");
        this.reason = reason;
        this.sdkCode = sdkCode;
    }
    public Reason reason() { return reason; }
    public String sdkCode() { return sdkCode; }
}
