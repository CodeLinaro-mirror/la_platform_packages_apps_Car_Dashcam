// ISnapshotCallback.aidl
package com.android.car.dashcam.source;

/**
 * Callback interface to receive snapshots.
 */
interface ISnapshotCallback {
    /**
     * Called when a new snapshot is available.
     *
     * @param snapshot The captured snapshot data.
     */
    oneway void onSnapshotReceived(in Snapshot snapshot);
}