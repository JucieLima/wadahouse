package br.com.wadahouse.model;

/** Effective operation outcomes. No UI or audio implementation dependency. */
public enum SoundEvent {
    ATTENDANCE_SUCCESS, ATTENDANCE_DUPLICATE, ATTENDANCE_ERROR, ATTENDANCE_PENDING,
    FINGERPRINT_UNKNOWN, FINGERPRINT_UNLINKED, NO_ELIGIBLE_CLASS,
    READER_DISCONNECTED, READER_RECONNECTED, ENROLLMENT_SUCCESS, ENROLLMENT_ERROR,
    /** Provisioned for a future SDK that reports each intermediate capture; currently unused. */
    ENROLLMENT_CAPTURE_SUCCESS, ENROLLMENT_CAPTURE_ERROR
}
