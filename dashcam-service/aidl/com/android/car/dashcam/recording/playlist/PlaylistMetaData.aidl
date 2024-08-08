// IPlaylistMetaData.aidl

package com.android.car.dashcam.recording.playlist;

/**
* Metadata for an HLS playlist
*/
parcelable PlaylistMetaData {

    List<SegmentMetaData> mSegments;
    String mThumbnailUri;
    long mSessionId;
    long mStartTimeStamp;
}