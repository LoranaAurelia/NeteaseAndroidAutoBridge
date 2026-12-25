package io.github.neteaseaa.bridge;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Minimal on-device status page; configuration remains in the LSPosed manager. */
public final class StatusActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        view.setPadding(padding, padding, padding, padding);
        view.setTextSize(16);
        view.setText("网易云 Android Auto 桥接\n\n"
                + "1. 在 LSPosed 中启用本模块，作用域选网易云音乐和 Android Auto。\n"
                + "2. 强制停止后重新打开网易云并开始播放。\n"
                + "3. 在 Android Auto 的媒体应用列表选择“网易云音乐”。\n\n"
                + "当前版本：播放/暂停、上一首、下一首、曲名和进度同步。\n"
                + "实验版 0.5.4 · 仅适配 AA 18.2.664664 的分屏卡片，点封面切换歌词，长按进度条拖动。");
        setContentView(view);
    }
}
