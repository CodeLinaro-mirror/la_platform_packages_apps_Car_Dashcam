// IRecordingLength.aidl

package com.android.car.dashcam.recording;

/**
 * Indefinite recording length type means a recording will continue until a recording interrupt is
 * sent. Definite recording length type requires a length, recording will continue for the time
 * indicated by length.
 */
parcelable RecordingLength {

    @LengthType int mLengthType;
    long mLength;
}

// LengthType enum for recording length types
enum LengthType {
    DEFINITE = 0,
    INDEFINITE = 1
}