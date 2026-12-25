package dev.carlospeter.phoneuse.adb;

import android.view.Surface;

// Everything the shell-identity helper can do. There is deliberately no way to run a command.
interface IDisplayService {
    void destroy() = 16777114;
    int create(in Surface surface, int width, int height, int dpi) = 1;
    // Opens the launcher screen of an installed app. Returns "" or a short reason.
    String launch(int displayId, String packageName) = 2;
    boolean touch(int displayId, int action, float x, float y, long downTime) = 3;
    boolean key(int displayId, int action, int keyCode, int metaState) = 4;
    boolean typeText(int displayId, String text) = 5;
    // The package in front on the display, or "".
    String front(int displayId) = 6;
    void release(int displayId) = 7;
    boolean hideKeyboard(int displayId) = 8;
    // The packages with a screen open on the display, one a line, front first.
    String apps(int displayId) = 9;
}
