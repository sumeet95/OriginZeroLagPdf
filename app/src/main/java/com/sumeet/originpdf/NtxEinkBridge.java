package com.sumeet.originpdf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.view.Surface;
import java.lang.reflect.Method;

public class NtxEinkBridge {

    public static final int MODE_RESET = 0;
    public static final int MODE_RECT_DU = 1026;
    public static final int MODE_A2_DITHER = 25165840;
    public static final int MODE_DU_DITHER = 25165826;
    public static final int MODE_GC16_NO_MERGE = -2147483644;

    public static void grantNtxEinkPermission(Context context, boolean enable) {
        Intent intent = new Intent("ntx.eink_control.CHANGE_PERMISSION");
        intent.putExtra("isPermissionNtxApp", enable);
        context.sendBroadcast(intent);
    }

    public static void sendRefreshBroadcast(Context context, String action, int updateMode) {
        Intent intent = new Intent(action);
        intent.putExtra("updatemode", updateMode);
        intent.putExtra("commandFromNtxApp", true);
        context.sendBroadcast(intent);
    }

    public static void enterFastStrokeMode(Context context) {
        grantNtxEinkPermission(context, true);
        sendRefreshBroadcast(context, "ntx.eink_control.GLOBAL_REFRESH", MODE_A2_DITHER);
        sendRefreshBroadcast(context, "ntx.eink_control.QUICK_REFRESH", MODE_DU_DITHER);
    }

    public static void exitFastStrokeMode(Context context) {
        sendRefreshBroadcast(context, "ntx.eink_control.GLOBAL_REFRESH", MODE_RESET);
        sendRefreshBroadcast(context, "ntx.eink_control.QUICK_REFRESH", MODE_GC16_NO_MERGE);
    }

    public static void triggerFullGc16Refresh(Context context) {
        grantNtxEinkPermission(context, true);
        sendRefreshBroadcast(context, "ntx.eink_control.GLOBAL_REFRESH", MODE_RESET);
    }

    public static Point getDigitizerOffset() {
        try {
            Method m = Surface.class.getMethod("getDigitizerOffset");
            Point p = (Point) m.invoke(null);
            if (p != null) return p;
        } catch (Exception ignored) {}
        return new Point(0, 0);
    }
}