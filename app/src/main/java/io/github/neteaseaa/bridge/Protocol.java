package io.github.neteaseaa.bridge;

/** IPC constants shared by the bridge app and code injected into 网易云. */
public final class Protocol {
    private Protocol() {}

    public static final String NETEASE_PACKAGE = "com.netease.cloudmusic";
    public static final String BRIDGE_PACKAGE = "io.github.neteaseaa.bridge";
    public static final String GEARHEAD_PACKAGE = "com.google.android.projection.gearhead";
    static final String STAR = NETEASE_PACKAGE + ".STAR";
    static final String EXTRA_HEART = "cloud_heart";
    static final String EXTRA_CAN_STAR = "cloud_can_star";
    public static final String ACTION_STATUS = BRIDGE_PACKAGE + ".STATUS";
    public static final String ACTION_LYRIC_STATUS = BRIDGE_PACKAGE + ".LYRIC_STATUS";
    public static final String ACTION_COMMAND = BRIDGE_PACKAGE + ".COMMAND";
    public static final String ACTION_GEARHEAD_SNAPSHOT = BRIDGE_PACKAGE + ".GEARHEAD_SNAPSHOT";
    public static final String ACTION_GEARHEAD_REQUEST = BRIDGE_PACKAGE + ".GEARHEAD_REQUEST";
    public static final String ACTION_GEARHEAD_UI_PROBE = BRIDGE_PACKAGE + ".GEARHEAD_UI_PROBE";
    public static final String UPSTREAM_LYRIC_ACTION =
            "io.github.andrealtb.lockscreenlyrics.action.EXTERNAL_LYRIC_DIRECT_V4";

    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_ARTIST = "artist";
    public static final String EXTRA_ALBUM = "album";
    public static final String EXTRA_MEDIA_ID = "media_id";
    public static final String EXTRA_DURATION = "duration";
    public static final String EXTRA_POSITION = "position";
    public static final String EXTRA_SPEED = "speed";
    public static final String EXTRA_UPDATE_TIME = "update_time";
    public static final String EXTRA_STATE = "state";
    public static final String EXTRA_COMMAND = "command";
    public static final String EXTRA_SEEK_POSITION = "seek_position";
    public static final String EXTRA_CUSTOM_ACTION = "custom_action";

    public static final String COMMAND_PLAY = "play";
    public static final String COMMAND_PAUSE = "pause";
    public static final String COMMAND_NEXT = "next";
    public static final String COMMAND_PREVIOUS = "previous";
    public static final String COMMAND_SEEK = "seek";
    public static final String COMMAND_CUSTOM = "custom";
}
