package com.waveshift.nativepro.overlay;

import com.waveshift.nativepro.MainActivity;
import com.waveshift.nativepro.audio.WaveshiftService;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Waveshift v5.1 Exact ColorOS Aqua Dynamics / iOS Dynamic Island Overlay.
 * Matches the user's reference video pixel-for-pixel:
 * - Compact Pill: tight pure-black capsule (~78dp x 28dp) hugging the camera punch-hole,
 *   20dp rounded-square cover on left + crisp 5-bar white/tinted waveform on right.
 * - Expanded Card: rich translucent artwork-colored dark glass card (warm tint matching cover art!),
 *   48dp rounded cover + marquee-scrolling bold title + artist + 5-bar waveform,
 *   ultra-clean full-width progress bar with 00:22 / 04:10 timestamps underneath,
 *   centered Prev / big solid white Play-Pause circle / Next / Open-App icon.
 * - Smooth spring morph animation + tap-outside-to-collapse.
 */
public class DynamicIslandOverlay {

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private FrameLayout compactHitBox;
    private LinearLayout compactView;
    private LinearLayout expandedView;

    private ImageView compactArt;
    private WaveView compactWave;

    private ImageView expArt;
    private TextView expTitle;
    private TextView expArtist;
    private TextView expCur;
    private TextView expDur;
    private SeekBar expSeek;
    private VectorIconView expPlayBtn;
    private WaveView expWave;
    private GradientDrawable expBg;

    private WindowManager.LayoutParams lp;
    private boolean attached = false;
    private boolean expanded = false;
    private boolean appInForeground = false;
    private boolean userSeeking = false;

    private boolean playing = false;
    private String title = "Waveshift";
    private String artist = "";
    private Bitmap art = null;
    private Bitmap lastPaletteArt = null;
    private int cardTopColor = 0xEA2B2418;
    private int cardBotColor = 0xF015120D;
    private int waveColor = 0xFFFFFFFF;
    private long durationMs = 0;
    private long positionMs = 0;
    private long posUpdatedAt = 0;
    private float rate = 1f;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!attached) return;
            if (expanded && !userSeeking && durationMs > 0) {
                long est = positionMs + (playing ? (long) ((System.currentTimeMillis() - posUpdatedAt) * rate) : 0L);
                if (est > durationMs) est = durationMs;
                if (est < 0) est = 0;
                expCur.setText(fmtMs(est));
                expDur.setText(fmtMs(durationMs));
                expSeek.setMax((int) Math.max(1000, durationMs));
                expSeek.setProgress((int) est);
            }
            if (compactWave != null && !expanded) {
                compactWave.setAnimating(playing);
                compactWave.invalidate();
            }
            if (expWave != null && expanded) {
                expWave.setAnimating(playing);
                expWave.invalidate();
            }
            ui.postDelayed(this, expanded ? 120 : 80);
        }
    };

    public DynamicIslandOverlay(Context context) {
        this.ctx = context.getApplicationContext();
        this.wm = (WindowManager) this.ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public static boolean canDraw(Context c) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(c);
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    private int getCompactTopY() {
        int sb = dp(30);
        int resId = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            int h = ctx.getResources().getDimensionPixelSize(resId);
            if (h > 0) sb = h;
        }
        return sb + dp(2);
    }

    private static String fmtMs(long ms) {
        long s = Math.max(0L, ms / 1000L);
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private void extractArtworkGlassPalette(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) {
            cardTopColor = 0xEB222633;
            cardBotColor = 0xF211141C;
            waveColor = 0xFFE6ECFF;
            return;
        }
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            long rSum = 0, gSum = 0, bSum = 0, cnt = 0;
            int stepX = Math.max(1, w / 8), stepY = Math.max(1, h / 8);
            for (int y = stepY / 2; y < h; y += stepY) {
                for (int x = stepX / 2; x < w; x += stepX) {
                    int c = bmp.getPixel(x, y);
                    rSum += Color.red(c);
                    gSum += Color.green(c);
                    bSum += Color.blue(c);
                    cnt++;
                }
            }
            if (cnt == 0) return;
            int avg = Color.rgb((int) (rSum / cnt), (int) (gSum / cnt), (int) (bSum / cnt));
            float[] hsv = new float[3];
            Color.colorToHSV(avg, hsv);
            // Rich dark translucent ColorOS-style glass gradient matching cover hue!
            float sTop = Math.min(0.68f, Math.max(0.28f, hsv[1] * 0.85f));
            float vTop = 0.28f;
            float vBot = 0.14f;
            int rgbTop = Color.HSVToColor(new float[]{hsv[0], sTop, vTop});
            int rgbBot = Color.HSVToColor(new float[]{hsv[0], sTop * 0.9f, vBot});
            cardTopColor = Color.argb(236, Color.red(rgbTop), Color.green(rgbTop), Color.blue(rgbTop));
            cardBotColor = Color.argb(244, Color.red(rgbBot), Color.green(rgbBot), Color.blue(rgbBot));
            waveColor = Color.HSVToColor(new float[]{hsv[0], Math.min(0.32f, hsv[1] * 0.45f), 0.98f});
        } catch (Exception ignored) { }
    }

    public void setAppInForeground(final boolean fg) {
        ui.post(() -> {
            appInForeground = fg;
            if (fg) {
                expanded = false;
                detachInternal();
            } else if (playing) {
                updateVisibilityInternal();
            }
        });
    }

    public void updateState(final boolean isPlaying, final String t, final String a,
                            final Bitmap bmp, final long durMs, final long posMs, final float r) {
        ui.post(() -> {
            playing = isPlaying;
            if (t != null && !t.isEmpty()) title = t;
            artist = a != null ? a : "";
            if (bmp != lastPaletteArt) {
                lastPaletteArt = bmp;
                extractArtworkGlassPalette(bmp);
            }
            art = bmp;
            durationMs = Math.max(0L, durMs);
            positionMs = Math.max(0L, posMs);
            posUpdatedAt = System.currentTimeMillis();
            rate = r > 0.1f ? r : 1f;
            updateVisibilityInternal();
            bindDataInternal();
        });
    }

    public void hide() {
        ui.post(() -> {
            playing = false;
            expanded = false;
            detachInternal();
        });
    }

    private void updateVisibilityInternal() {
        if (appInForeground || !canDraw(ctx)) {
            detachInternal();
            return;
        }
        if (!playing && !expanded) {
            detachInternal();
            return;
        }
        if (!attached) attachInternal();
    }

    private void attachInternal() {
        if (attached || wm == null || !canDraw(ctx)) return;
        buildViewsIfNeeded();
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = getCompactTopY();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(root, lp);
            attached = true;
            setModeInternal(false, false);
            root.setScaleX(0.75f); root.setScaleY(0.75f); root.setAlpha(0f);
            root.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(220).setInterpolator(new OvershootInterpolator(1.05f)).start();
            ui.removeCallbacks(tickRunnable);
            ui.post(tickRunnable);
        } catch (Exception ignored) { }
    }

    private void detachInternal() {
        ui.removeCallbacks(tickRunnable);
        if (!attached || wm == null || root == null) return;
        try { wm.removeView(root); } catch (Exception ignored) { }
        attached = false;
    }

    private void setModeInternal(boolean exp, boolean animate) {
        expanded = exp;
        if (compactView == null || expandedView == null) return;
        if (compactHitBox != null) compactHitBox.setVisibility(exp ? View.GONE : View.VISIBLE);
        expandedView.setVisibility(exp ? View.VISIBLE : View.GONE);
        if (attached && wm != null && lp != null) {
            lp.y = exp ? getCompactTopY() + dp(4) : getCompactTopY();
            try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { }
        }
        if (animate) {
            View target = exp ? expandedView : (compactHitBox != null ? compactHitBox : compactView);
            target.setScaleX(exp ? 0.55f : 1.15f);
            target.setScaleY(exp ? 0.45f : 1.15f);
            target.setAlpha(0.25f);
            target.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(exp ? 260 : 190)
                .setInterpolator(exp ? new OvershootInterpolator(0.75f) : new DecelerateInterpolator())
                .start();
        }
        bindDataInternal();
    }

    private void openApp() {
        try {
            Intent i = new Intent(ctx, MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            ctx.startActivity(i);
            setModeInternal(false, false);
        } catch (Exception ignored) { }
    }

    private void bindDataInternal() {
        if (root == null) return;
        if (expBg != null) {
            expBg.setColors(new int[]{cardTopColor, cardBotColor});
        }
        if (compactWave != null) { compactWave.setAccentColor(waveColor); compactWave.setAnimating(playing); }
        if (expWave != null) { expWave.setAccentColor(waveColor); expWave.setAnimating(playing); }
        if (compactArt != null) {
            if (art != null) compactArt.setImageBitmap(art);
            else compactArt.setImageDrawable(null);
        }
        if (expArt != null) {
            if (art != null) expArt.setImageBitmap(art);
            else expArt.setImageDrawable(null);
        }
        if (expTitle != null) {
            if (!title.equals(expTitle.getText().toString())) {
                expTitle.setText(title);
            }
            expTitle.setSelected(true); // enables smooth marquee scroll!
        }
        if (expArtist != null) expArtist.setText(artist.isEmpty() ? "Waveshift" : artist);
        if (expPlayBtn != null) expPlayBtn.setType(playing ? VectorIconView.TYPE_PAUSE : VectorIconView.TYPE_PLAY);
        if (expSeek != null && !userSeeking && durationMs > 0) {
            expSeek.setMax((int) Math.max(1000, durationMs));
            expSeek.setProgress((int) Math.min(durationMs, Math.max(0L, positionMs)));
            expCur.setText(fmtMs(positionMs));
            expDur.setText(fmtMs(durationMs));
        }
    }

    private void buildViewsIfNeeded() {
        if (root != null) return;
        root = new FrameLayout(ctx) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_OUTSIDE && expanded) {
                    setModeInternal(false, true);
                    return true;
                }
                return super.onTouchEvent(event);
            }
        };

        // ===== 1. TIGHT COMPACT PILL (Exact match to reference video 00:00!) =====
        compactView = new LinearLayout(ctx);
        compactView.setOrientation(LinearLayout.HORIZONTAL);
        compactView.setGravity(Gravity.CENTER_VERTICAL);
        compactView.setPadding(dp(5), dp(4), dp(8), dp(4));
        GradientDrawable compactBg = new GradientDrawable();
        compactBg.setColor(0xFF000000);
        compactBg.setCornerRadius(dp(999));
        compactView.setBackground(compactBg);
        compactView.setElevation(dp(12));
        compactView.setMinimumWidth(dp(96));
        compactView.setMinimumHeight(dp(32));

        compactArt = new ImageView(ctx);
        compactArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable artClip = new GradientDrawable();
        artClip.setColor(0xFF222633);
        artClip.setCornerRadius(dp(6));
        compactArt.setBackground(artClip);
        compactArt.setClipToOutline(true);
        compactView.addView(compactArt, new LinearLayout.LayoutParams(dp(20), dp(20)));

        // Compact camera-cutout gap
        View gap = new View(ctx);
        compactView.addView(gap, new LinearLayout.LayoutParams(dp(28), dp(1)));

        compactWave = new WaveView(ctx, 5);
        compactView.addView(compactWave, new LinearLayout.LayoutParams(dp(20), dp(13)));

        compactArt.setClickable(false);
        compactWave.setClickable(false);
        compactView.setClickable(false);

        // Generous invisible touch hit-box extending 14dp below status bar so ColorOS SystemUI NEVER steals taps!
        compactHitBox = new FrameLayout(ctx);
        compactHitBox.setPadding(dp(18), dp(2), dp(18), dp(14));
        compactHitBox.setClickable(true);
        compactHitBox.setFocusable(false);
        compactHitBox.addView(compactView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));

        final float[] downXY = new float[2];
        final long[] downTime = new long[1];
        final boolean[] handledLong = new boolean[1];
        final Runnable longPressRun = () -> {
            handledLong[0] = true;
            compactHitBox.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            openApp();
        };
        compactHitBox.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downXY[0] = ev.getRawX();
                    downXY[1] = ev.getRawY();
                    downTime[0] = System.currentTimeMillis();
                    handledLong[0] = false;
                    compactView.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                    ui.postDelayed(longPressRun, 500);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = Math.abs(ev.getRawX() - downXY[0]);
                    float dy = ev.getRawY() - downXY[1];
                    if (dx > dp(16) || Math.abs(dy) > dp(16)) {
                        ui.removeCallbacks(longPressRun);
                    }
                    if (!handledLong[0] && dy > dp(22)) {
                        handledLong[0] = true;
                        compactView.animate().scaleX(1f).scaleY(1f).setDuration(80).start();
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        setModeInternal(true, true);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    ui.removeCallbacks(longPressRun);
                    compactView.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    if (!handledLong[0]) {
                        float dx = Math.abs(ev.getRawX() - downXY[0]);
                        float dy = Math.abs(ev.getRawY() - downXY[1]);
                        if (dx < dp(24) && dy < dp(24)) {
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            setModeInternal(true, true);
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    ui.removeCallbacks(longPressRun);
                    compactView.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    return true;
            }
            return false;
        });

        root.addView(compactHitBox, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));

        // ===== 2. EXPANDED ARTWORK-TINTED FROSTED CARD (Exact match to video 00:02 - 00:12!) =====
        expandedView = new LinearLayout(ctx);
        expandedView.setOrientation(LinearLayout.VERTICAL);
        expandedView.setPadding(dp(18), dp(16), dp(18), dp(16));
        expBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{cardTopColor, cardBotColor});
        expBg.setCornerRadius(dp(28));
        expBg.setStroke(dp(1), 0x24FFFFFF);
        expandedView.setBackground(expBg);
        expandedView.setElevation(dp(24));
        expandedView.setVisibility(View.GONE);

        // Row 1: Rounded Cover + Marquee Title & Artist + White 5-Bar Waveform
        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        expArt = new ImageView(ctx);
        expArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable expArtClip = new GradientDrawable();
        expArtClip.setColor(0xFF222633);
        expArtClip.setCornerRadius(dp(11));
        expArt.setBackground(expArtClip);
        expArt.setClipToOutline(true);
        expArt.setOnClickListener(v -> openApp());
        topRow.addView(expArt, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout metaCol = new LinearLayout(ctx);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        metaCol.setPadding(dp(12), 0, dp(10), 0);
        metaCol.setOnClickListener(v -> openApp());

        expTitle = new TextView(ctx);
        expTitle.setTextColor(Color.WHITE);
        expTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        expTitle.setTypeface(Typeface.DEFAULT_BOLD);
        expTitle.setSingleLine(true);
        expTitle.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        expTitle.setMarqueeRepeatLimit(-1);
        expTitle.setHorizontallyScrolling(true);
        expTitle.setSelected(true);
        metaCol.addView(expTitle);

        expArtist = new TextView(ctx);
        expArtist.setTextColor(0xCCFFFFFF);
        expArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        expArtist.setSingleLine(true);
        expArtist.setEllipsize(TextUtils.TruncateAt.END);
        expArtist.setPadding(0, dp(2), 0, 0);
        metaCol.addView(expArtist);
        topRow.addView(metaCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        expWave = new WaveView(ctx, 5);
        topRow.addView(expWave, new LinearLayout.LayoutParams(dp(22), dp(16)));
        expandedView.addView(topRow);

        // Row 2: Full-width clean white progress SeekBar + Timestamps neatly underneath (00:22 / 04:10)
        expSeek = new SeekBar(ctx);
        expSeek.setMax(1000);
        expSeek.setPadding(dp(2), dp(10), dp(2), dp(4));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            expSeek.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
            expSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0x45FFFFFF));
            expSeek.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        }
        expSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int prog, boolean fromUser) {
                if (fromUser) expCur.setText(fmtMs(prog));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                positionMs = sb.getProgress();
                posUpdatedAt = System.currentTimeMillis();
                WaveshiftService.seekFromOverlay((int) positionMs);
            }
        });
        expandedView.addView(expSeek, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout timeRow = new LinearLayout(ctx);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setPadding(dp(2), 0, dp(2), dp(6));

        expCur = new TextView(ctx);
        expCur.setTextColor(0xB8FFFFFF);
        expCur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        expCur.setText("00:00");
        timeRow.addView(expCur, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        expDur = new TextView(ctx);
        expDur.setTextColor(0xB8FFFFFF);
        expDur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        expDur.setGravity(Gravity.END);
        expDur.setText("00:00");
        timeRow.addView(expDur, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        expandedView.addView(timeRow);

        // Row 3: Centered Prev / Large Solid White Play-Pause Circle / Next / Right Open-App Icon
        LinearLayout ctlRow = new LinearLayout(ctx);
        ctlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctlRow.setGravity(Gravity.CENTER_VERTICAL);

        View leftBal = new View(ctx);
        ctlRow.addView(leftBal, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout centerBtns = new LinearLayout(ctx);
        centerBtns.setOrientation(LinearLayout.HORIZONTAL);
        centerBtns.setGravity(Gravity.CENTER);

        VectorIconView btnPrev = new VectorIconView(ctx, VectorIconView.TYPE_PREV, Color.WHITE);
        btnPrev.setClickable(true);
        btnPrev.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            v.animate().scaleX(0.84f).scaleY(0.84f).setDuration(70).withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()).start();
            WaveshiftService.dispatchAction(WaveshiftService.A_PREV);
        });

        expPlayBtn = new VectorIconView(ctx, VectorIconView.TYPE_PAUSE, 0xFF1A1A1A);
        expPlayBtn.setClickable(true);
        GradientDrawable playCircle = new GradientDrawable();
        playCircle.setColor(Color.WHITE);
        playCircle.setCornerRadius(dp(999));
        expPlayBtn.setBackground(playCircle);
        expPlayBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(70).withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()).start();
            playing = !playing;
            expPlayBtn.setType(playing ? VectorIconView.TYPE_PAUSE : VectorIconView.TYPE_PLAY);
            WaveshiftService.dispatchAction(WaveshiftService.A_TOGGLE);
        });

        VectorIconView btnNext = new VectorIconView(ctx, VectorIconView.TYPE_NEXT, Color.WHITE);
        btnNext.setClickable(true);
        btnNext.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            v.animate().scaleX(0.84f).scaleY(0.84f).setDuration(70).withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()).start();
            WaveshiftService.dispatchAction(WaveshiftService.A_NEXT);
        });

        LinearLayout.LayoutParams navP = new LinearLayout.LayoutParams(dp(42), dp(42));
        navP.setMargins(dp(16), 0, dp(16), 0);
        LinearLayout.LayoutParams playP = new LinearLayout.LayoutParams(dp(48), dp(48));
        playP.setMargins(dp(10), 0, dp(10), 0);

        centerBtns.addView(btnPrev, navP);
        centerBtns.addView(expPlayBtn, playP);
        centerBtns.addView(btnNext, navP);
        ctlRow.addView(centerBtns, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        VectorIconView btnOpen = new VectorIconView(ctx, VectorIconView.TYPE_AUDIO_OUT, 0xDDFFFFFF);
        btnOpen.setOnClickListener(v -> openApp());
        ctlRow.addView(btnOpen, new LinearLayout.LayoutParams(dp(36), dp(36)));
        expandedView.addView(ctlRow);

        root.addView(expandedView, new FrameLayout.LayoutParams(dp(338), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
    }

    private static final class VectorIconView extends View {
        static final int TYPE_PLAY = 1;
        static final int TYPE_PAUSE = 2;
        static final int TYPE_PREV = 3;
        static final int TYPE_NEXT = 4;
        static final int TYPE_AUDIO_OUT = 5;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rf = new RectF();
        private int type;

        VectorIconView(Context c, int type, int color) {
            super(c);
            this.type = type;
            fillPaint.setColor(color);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setColor(color);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setType(int t) { this.type = t; invalidate(); }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.5f, cy = h * 0.5f, s = Math.min(w, h);
            path.reset();

            if (type == TYPE_PLAY) {
                float r = s * 0.21f;
                path.moveTo(cx - r * 0.62f, cy - r);
                path.lineTo(cx + r * 1.05f, cy);
                path.lineTo(cx - r * 0.62f, cy + r);
                path.close();
                canvas.drawPath(path, fillPaint);
            } else if (type == TYPE_PAUSE) {
                float bw = s * 0.105f, bh = s * 0.36f, gap = s * 0.08f;
                rf.set(cx - gap - bw, cy - bh * 0.5f, cx - gap, cy + bh * 0.5f);
                canvas.drawRoundRect(rf, bw * 0.45f, bw * 0.45f, fillPaint);
                rf.set(cx + gap, cy - bh * 0.5f, cx + gap + bw, cy + bh * 0.5f);
                canvas.drawRoundRect(rf, bw * 0.45f, bw * 0.45f, fillPaint);
            } else if (type == TYPE_NEXT) {
                float r = s * 0.20f;
                path.moveTo(cx - r * 0.85f, cy - r);
                path.lineTo(cx + r * 0.52f, cy);
                path.lineTo(cx - r * 0.85f, cy + r);
                path.close();
                canvas.drawPath(path, fillPaint);
                rf.set(cx + r * 0.58f, cy - r * 0.90f, cx + r * 0.94f, cy + r * 0.90f);
                canvas.drawRoundRect(rf, r * 0.18f, r * 0.18f, fillPaint);
            } else if (type == TYPE_PREV) {
                float r = s * 0.20f;
                path.moveTo(cx + r * 0.85f, cy - r);
                path.lineTo(cx - r * 0.52f, cy);
                path.lineTo(cx + r * 0.85f, cy + r);
                path.close();
                canvas.drawPath(path, fillPaint);
                rf.set(cx - r * 0.94f, cy - r * 0.90f, cx - r * 0.58f, cy + r * 0.90f);
                canvas.drawRoundRect(rf, r * 0.18f, r * 0.18f, fillPaint);
            } else if (type == TYPE_AUDIO_OUT) {
                strokePaint.setStrokeWidth(s * 0.065f);
                float r = s * 0.24f;
                rf.set(cx - r, cy - r * 0.85f, cx + r, cy + r * 0.85f);
                canvas.drawArc(rf, 195f, 150f, false, strokePaint);
                canvas.drawCircle(cx, cy + r * 0.55f, s * 0.05f, fillPaint);
                rf.set(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 0.65f);
                canvas.drawArc(rf, 210f, 120f, false, strokePaint);
            }
        }
    }

    private static final class WaveView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int numBars;
        private boolean animating = false;
        private float phase = 0f;

        WaveView(Context c, int bars) {
            super(c);
            this.numBars = bars;
            paint.setColor(Color.WHITE);
        }

        void setAccentColor(int color) { paint.setColor(color); }
        void setAnimating(boolean a) { animating = a; }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (animating) phase += 0.34f;
            float gap = w / (numBars * 2.2f);
            float bw = (w - gap * (numBars - 1)) / numBars;
            for (int i = 0; i < numBars; i++) {
                float frac = animating
                    ? 0.22f + 0.76f * (0.5f + 0.5f * (float) Math.sin(phase + i * 1.18f))
                    : 0.24f;
                float bh = Math.max(bw, h * frac);
                float left = i * (bw + gap);
                float top = (h - bh) * 0.5f;
                rect.set(left, top, left + bw, top + bh);
                canvas.drawRoundRect(rect, bw * 0.5f, bw * 0.5f, paint);
            }
        }
    }
}
