package com.example.glassclock;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class GlassClockModule implements IXposedHookLoadPackage {

    private static final String TAG = "GlassClock";
    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";

    private static final String[] CANDIDATE_CLOCK_CLASSES = {
            "com.android.systemui.shared.clocks.view.FlexClockTextView",
            "com.android.systemui.shared.clocks.view.FlexClockViewGroup",
            "com.samsung.android.uniform.widget.ClockNonePaddingTextView",
    };

    private final Map<View, WeakReference<Bitmap>> glassCache = new HashMap<>();
    private final Map<View, int[]> glassCacheSize = new HashMap<>();

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!SYSTEMUI_PACKAGE.equals(lpparam.packageName)) {
            return;
        }

        int hookedCount = 0;
        for (String className : CANDIDATE_CLOCK_CLASSES) {
            try {
                Class<?> clockClass = XposedHelpers.findClass(className, lpparam.classLoader);
                hookClockView(clockClass);
                hookedCount++;
                log("нашёл и захукал класс часов: " + className);
            } catch (Throwable t) {
                // Этого класса нет в этой версии One UI — пробуем следующий кандидат.
            }
        }

        if (hookedCount == 0) {
            log("ни один известный класс часов не найден — в этой версии One UI");
            log("класс часов снова переименован. Добавь новое имя в CANDIDATE_CLOCK_CLASSES.");
        }
    }

    private void hookClockView(Class<?> clockClass) {
        XposedHelpers.findAndHookMethod(clockClass, "onDraw", Canvas.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            View view = (View) param.thisObject;
                            Canvas canvas = (Canvas) param.args[0];
                            drawGlassBehind(view, canvas);
                        } catch (Throwable t) {
                            log("drawGlassBehind упал: " + t);
                        }
                    }
                });
    }

    private void drawGlassBehind(View view, Canvas canvas) {
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        Bitmap glass = getOrBuildGlassBitmap(view, w, h);
        if (glass != null) {
            canvas.drawBitmap(glass, 0f, 0f, null);
        }
    }

    private Bitmap getOrBuildGlassBitmap(View view, int w, int h) {
        int[] cachedSize = glassCacheSize.get(view);
        if (cachedSize != null && cachedSize[0] == w && cachedSize[1] == h) {
            WeakReference<Bitmap> ref = glassCache.get(view);
            Bitmap cached = ref != null ? ref.get() : null;
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
        }

        Bitmap bitmap = buildGlassBitmap(w, h);
        glassCache.put(view, new WeakReference<>(bitmap));
        glassCacheSize.put(view, new int[]{w, h});
        return bitmap;
    }

    private Bitmap buildGlassBitmap(int w, int h) {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas softwareCanvas = new Canvas(bitmap);

        float radius = Math.min(w, h) * 0.28f;
        RectF rect = new RectF(
                w * 0.04f, h * 0.08f,
                w * 0.96f, h * 0.92f
        );

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(Color.argb(40, 255, 255, 255));
        fill.setMaskFilter(new BlurMaskFilter(Math.max(6f, h * 0.05f), BlurMaskFilter.Blur.NORMAL));
        softwareCanvas.drawRoundRect(rect, radius, radius, fill);

        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1.5f, h * 0.01f));
        rim.setColor(Color.argb(90, 255, 255, 255));
        softwareCanvas.drawRoundRect(rect, radius, radius, rim);

        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(Color.argb(30, 0, 0, 0));
        shadow.setMaskFilter(new BlurMaskFilter(Math.max(8f, h * 0.06f), BlurMaskFilter.Blur.NORMAL));
        RectF shadowRect = new RectF(rect.left, rect.top + h * 0.03f, rect.right, rect.bottom + h * 0.03f);
        softwareCanvas.drawRoundRect(shadowRect, radius, radius, shadow);

        return bitmap;
    }

    private void log(String msg) {
        XposedBridge.log(TAG + ": " + msg);
    }
}
