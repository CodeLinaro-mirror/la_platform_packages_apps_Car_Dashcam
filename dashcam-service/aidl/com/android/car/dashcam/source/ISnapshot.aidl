// ISnapshot.aidl

package com.android.car.dashcam.source;

import android.graphics.Bitmap;

/**
 * Represents a snapshot.
 */
parcelable Snapshot {

    Bitmap image;
    long timestamp;
    Location location;
}
