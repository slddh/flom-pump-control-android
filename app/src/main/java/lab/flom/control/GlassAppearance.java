package lab.flom.control;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Draws the same ambient field behind the screen and through its optical controls. */
final class GlassAppearance {
    static final int BACKGROUND = 0xff0a1120;

    enum Tone {
        NEUTRAL(0x46273855, 0xff253953),
        START(0x96205e55, 0xff19443e),
        STOP(0xa472293b, 0xff542937);

        final int shaderTint, flatColor;
        Tone(int shaderTint, int flatColor) {
            this.shaderTint = shaderTint;
            this.flatColor = flatColor;
        }
    }

    private final View scene;
    private final float density;
    private final List<Surface> controls = new ArrayList<>();
    private final int[] sceneLocation = new int[2];
    private final int[] controlLocation = new int[2];
    private final String ambientSource, surfaceSource;
    private boolean opaque, shaderUnavailable;

    GlassAppearance(View scene) {
        this.scene = scene;
        Context context = scene.getContext();
        density = scene.getResources().getDisplayMetrics().density;
        ambientSource = readShader(context, R.raw.glass_ambient);
        surfaceSource = readShader(context, R.raw.glass_surface);
        shaderUnavailable = ambientSource.isEmpty() || surfaceSource.isEmpty();
    }

    Drawable background() { return new Ambient(); }

    Drawable button(View owner, Tone tone) {
        Surface surface = new Surface(owner, tone);
        controls.add(surface);
        owner.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> surface.invalidateSelf());
        return surface;
    }

    void setHighContrast(boolean highContrast) {
        if (opaque == highContrast) return;
        opaque = highContrast;
        scene.invalidate();
        invalidateControls();
    }

    void invalidateControls() { controls.forEach(Drawable::invalidateSelf); }

    private static String readShader(Context context, int id) {
        try (InputStream input = context.getResources().openRawResource(id)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w("FlomGlass", "Unable to load shader", e);
            return "";
        }
    }

    private RuntimeShader compile(String source) {
        try {
            return new RuntimeShader(source);
        } catch (IllegalArgumentException e) {
            shaderUnavailable = true;
            scene.postInvalidate();
            controls.forEach(Drawable::invalidateSelf);
            Log.w("FlomGlass", "Using the flat appearance on this device", e);
            return null;
        }
    }

    private boolean useOptics(Canvas canvas) { return canvas.isHardwareAccelerated() && !opaque && !shaderUnavailable; }

    private abstract static class Layer extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int alpha = 255;

        @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override public int getAlpha() { return alpha; }
        @Override public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); invalidateSelf(); }
        @SuppressWarnings("deprecation") @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        void color(int color) { paint.setColor(color); paint.setAlpha(alpha); }
    }

    private final class Ambient extends Layer {
        private RuntimeShader shader;
        private Shader fallback;

        @Override protected void onBoundsChange(Rect bounds) {
            if (!bounds.isEmpty()) {
                fallback = new LinearGradient(0, 0, bounds.width(), bounds.height(),
                        new int[]{0xff13213b, 0xff153347, BACKGROUND}, null, Shader.TileMode.CLAMP);
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            color(BACKGROUND);
            paint.setShader(opaque ? null : fallback);
            if (useOptics(canvas)) {
                if (shader == null) shader = compile(ambientSource);
                if (shader != null) {
                    shader.setFloatUniform("sceneSize", bounds.width(), bounds.height());
                    paint.setShader(shader);
                }
            }
            canvas.drawRect(bounds, paint);
        }
    }

    private final class Surface extends Layer {
        private final View owner;
        private final Tone tone;
        private RuntimeShader shader, ambient;
        private boolean enabled = true, highlighted;
        private Shader fallback;

        Surface(View owner, Tone tone) {
            this.owner = owner;
            this.tone = tone;
        }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] state) {
            boolean nextEnabled = false;
            boolean nextHighlighted = false;
            for (int flag : state) {
                nextEnabled |= flag == android.R.attr.state_enabled;
                nextHighlighted |= flag == android.R.attr.state_pressed || flag == android.R.attr.state_focused;
            }
            boolean changed = enabled != nextEnabled || highlighted != nextHighlighted;
            enabled = nextEnabled;
            highlighted = nextHighlighted;
            if (changed) invalidateSelf();
            return changed;
        }

        @Override protected void onBoundsChange(Rect bounds) {
            if (!bounds.isEmpty()) {
                fallback = new LinearGradient(0, 0, 0, bounds.height(), 0xff475c72,
                        tone.flatColor, Shader.TileMode.CLAMP);
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            float radius = bounds.height() * 0.5f;
            paint.setStyle(Paint.Style.FILL);
            color(enabled ? tone.flatColor : 0xff1b2538);
            paint.setShader(enabled && !opaque ? fallback : null);
            boolean optical = useOptics(canvas) && scene.getWidth() > 0 && scene.getHeight() > 0;
            if (optical) {
                prepareShader(bounds);
                optical = shader != null;
                if (optical) paint.setShader(shader);
            }
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
            if (!optical || highlighted) {
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(density * (highlighted ? 2f : 1f));
                color(highlighted ? 0xffe0f5ff : opaque && enabled ? 0xff9eb5cb : 0xff5c718a);
                float inset = paint.getStrokeWidth() * 0.5f;
                canvas.drawRoundRect(bounds.left + inset, bounds.top + inset,
                        bounds.right - inset, bounds.bottom - inset, radius - inset, radius - inset, paint);
            }
        }

        private void prepareShader(Rect bounds) {
            if (shader == null) {
                ambient = compile(ambientSource);
                if (ambient == null) return;
                shader = compile(surfaceSource);
                if (shader == null) return;
                int tint = tone.shaderTint;
                shader.setFloatUniform("tint", Color.red(tint) / 255f, Color.green(tint) / 255f,
                        Color.blue(tint) / 255f, Color.alpha(tint) / 255f);
                shader.setFloatUniform("density", density);
            }

            scene.getLocationInWindow(sceneLocation);
            owner.getLocationInWindow(controlLocation);
            ambient.setFloatUniform("sceneSize", scene.getWidth(), scene.getHeight());
            shader.setInputShader("ambient", ambient);
            shader.setFloatUniform("sceneOrigin", controlLocation[0] - sceneLocation[0], controlLocation[1] - sceneLocation[1]);
            shader.setFloatUniform("surfaceSize", bounds.width(), bounds.height());
            shader.setFloatUniform("interaction", enabled ? 1f : 0.42f, highlighted ? 1f : 0f);
        }
    }
}
