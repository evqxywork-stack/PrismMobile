package com.kdt;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.movtery.anim.animations.Animations;
import com.movtery.zalithlauncher.databinding.ViewLoggerBinding;
import com.movtery.zalithlauncher.setting.AllSettings;
import com.movtery.zalithlauncher.utils.anim.ViewAnimUtils;

import net.kdt.pojavlaunch.Logger;

/**
 * A class able to display logs to the user.
 * It has support for the Logger class
 */
public class LoggerView extends ConstraintLayout {
    private static final long LOG_FLUSH_MS = 100L;
    private static final int MAX_VISIBLE_LOG_CHARS = 65536;
    private final LogUiBuffer pendingLogs = new LogUiBuffer(32768);
    private final Runnable flushRunnable = this::flushLog;
    private volatile boolean captureEnabled;
    // The JNI logger is a singleton. An old view detaching must not disable a newer view.
    private static Logger.eventLogListener activeListener;
    private Logger.eventLogListener mLogListener;
    private ViewLoggerBinding binding;
    private boolean isShowing = false;

    public LoggerView(@NonNull Context context) {
        this(context, null);
    }

    public LoggerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        // Triggers the log view shown state by default when viewing it
        binding.toggleLog.setChecked(visibility == VISIBLE);
    }

    public void toggleViewWithAnim() {
        setVisibilityWithAnim(!isShowing);
    }

    public void setVisibilityWithAnim(boolean visibility) {
        if (isShowing == visibility) return;
        isShowing = visibility;

        ViewAnimUtils.setViewAnim(this,
                visibility ? Animations.BounceInUp : Animations.SlideOutDown,
                (long) (AllSettings.getAnimationSpeed().getValue() * 0.7),
                () -> setVisibility(VISIBLE),
                () -> setVisibility(visibility ? VISIBLE : GONE));
    }

    /**
     * 强制展示日志，如果点击关闭按钮，那么将进行回调
     */
    public void forceShow(OnCloseClickListener listener) {
        setVisibilityWithAnim(true);
        binding.cancel.setOnClickListener(v -> listener.onClick());
    }

    /**
     * Inflate the layout, and add component behaviors
     */
    private void init() {
        binding = ViewLoggerBinding.inflate(LayoutInflater.from(getContext()), this, true);

        com.movtery.zalithlauncher.ui.dotcraft.PrismSkin.apply(this);
        binding.logView.setTypeface(Typeface.MONOSPACE);
        binding.logView.setMaxLines(Integer.MAX_VALUE);
        binding.logView.setEllipsize(null);
        binding.logView.setVisibility(GONE);

        // Native logger still writes the complete latestlog.txt; only UI rendering is batched.
        mLogListener = text -> {
            if (captureEnabled && pendingLogs.append(text)) postDelayed(flushRunnable, LOG_FLUSH_MS);
        };

        // Toggle log visibility
        binding.toggleLog.setOnCheckedChangeListener(
                (compoundButton, isChecked) -> {
                    binding.logView.setVisibility(isChecked ? VISIBLE : GONE);
                    if (isChecked) {
                        startCapture();
                    } else {
                        stopCapture();
                        binding.logView.setText("");
                    }
                });
        binding.toggleLog.setChecked(false);

        // Remove the loggerView from the user View
        binding.cancel.setOnClickListener(view -> setVisibilityWithAnim(false));

        // Set the scroll view
        binding.scroll.setKeepFocusing(true);

        //Set up the autoscroll switch
        binding.toggleAutoscroll.setOnCheckedChangeListener(
                (compoundButton, isChecked) -> {
                    if (isChecked) binding.scroll.fullScroll(View.FOCUS_DOWN);
                    binding.scroll.setKeepFocusing(isChecked);
                }
        );
        binding.toggleAutoscroll.setChecked(true);

    }

    private void startCapture() {
        if (mLogListener == null || captureEnabled) return;
        captureEnabled = true;
        activeListener = mLogListener;
        Logger.setLogListener(mLogListener);
    }

    private void stopCapture() {
        captureEnabled = false;
        pendingLogs.clear();
        removeCallbacks(flushRunnable);
        if (mLogListener != null && activeListener == mLogListener) {
            activeListener = null;
            Logger.setLogListener(null);
        }
    }

    private void flushLog() {
        String batch = pendingLogs.drain();
        if (!captureEnabled || batch.isEmpty()) return;
        CharSequence visible = binding.logView.getText();
        if (visible.length() + batch.length() > MAX_VISIBLE_LOG_CHARS) {
            binding.logView.setText(LogUiBuffer.boundedTail(visible, batch, MAX_VISIBLE_LOG_CHARS));
        } else {
            binding.logView.append(batch);
        }
        if (binding.scroll.isKeepFocusing()) binding.scroll.fullScroll(View.FOCUS_DOWN);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopCapture();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (binding.toggleLog.isChecked()) startCapture();
    }

    public ViewLoggerBinding getBinding() {
        return binding;
    }

    public interface OnCloseClickListener {
        void onClick();
    }
}
