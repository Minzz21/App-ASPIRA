package com.android.aspirabeta;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class VoiceRecorderActivity extends AppCompatActivity {

    private static final String TAG = "VoiceRecorder";
    private static final int REQUEST_RECORD_AUDIO_PERMISSION = 200;

    // UI
    private FrameLayout btnMicContainer;
    private ImageView ivMicIcon;
    private TextView tvHoldLabel, tvTimer, tvInfoText;
    private View pulseRing, ringOuter, ringMiddle, ringInner;

    // Recording
    private MediaRecorder mediaRecorder;
    private boolean isRecording = false;
    private String currentFilePath;

    // Timer
    private Handler timerHandler = new Handler(Looper.getMainLooper());
    private int elapsedSeconds = 0;

    // Animations
    private AnimatorSet pulseAnimSet;
    private AnimatorSet ringBreathAnimSet;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_voice_recorder);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initViews();
        setupMicButton();
        startIdleBreathAnimation();
    }

    private void initViews() {
        btnMicContainer = findViewById(R.id.btnMicContainer);
        ivMicIcon = findViewById(R.id.ivMicIcon);
        tvHoldLabel = findViewById(R.id.tvHoldLabel);
        tvTimer = findViewById(R.id.tvTimer);
        tvInfoText = findViewById(R.id.tvInfoText);
        pulseRing = findViewById(R.id.pulseRing);
        ringOuter = findViewById(R.id.ringOuter);
        ringMiddle = findViewById(R.id.ringMiddle);
        ringInner = findViewById(R.id.ringInner);
    }

    private void setupMicButton() {
        btnMicContainer.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    if (checkPermission()) {
                        startRecording();
                    } else {
                        requestPermission();
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (isRecording) {
                        stopRecordingAndNavigateToReview();
                    }
                    return true;
            }
            return false;
        });
    }

    // ==================== PERMISSION ====================

    private boolean checkPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermission() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQUEST_RECORD_AUDIO_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_RECORD_AUDIO_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Izin diberikan. Tahan tombol untuk merekam.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Izin merekam audio diperlukan", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ==================== RECORDING ====================

    private void startRecording() {
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String fileName = "ASPIRA_" + timeStamp + ".m4a";
        File outputDir = getExternalFilesDir(null);
        if (outputDir == null) outputDir = getFilesDir();
        currentFilePath = new File(outputDir, fileName).getAbsolutePath();

        mediaRecorder = new MediaRecorder();
        mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        mediaRecorder.setOutputFile(currentFilePath);

        try {
            mediaRecorder.prepare();
            mediaRecorder.start();
            isRecording = true;

            updateUIRecording();
            elapsedSeconds = 0;
            timerHandler.post(timerRunnable);
            startPulseAnimation();

        } catch (IOException e) {
            Log.e(TAG, "Recording failed", e);
            Toast.makeText(this, "Gagal merekam: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRecordingAndNavigateToReview() {
        if (!isRecording) return;

        try {
            mediaRecorder.stop();
            mediaRecorder.release();
        } catch (RuntimeException e) {
            Log.e(TAG, "Stop failed", e);
        }
        mediaRecorder = null;
        isRecording = false;

        int duration = elapsedSeconds;
        timerHandler.removeCallbacks(timerRunnable);
        stopPulseAnimation();
        updateUIIdle();

        // Navigate to ReviewActivity
        Intent intent = new Intent(this, ReviewActivity.class);
        intent.putExtra(ReviewActivity.EXTRA_AUDIO_PATH, currentFilePath);
        intent.putExtra(ReviewActivity.EXTRA_DURATION, duration);
        startActivity(intent);
    }

    // ==================== UI UPDATES ====================

    private void updateUIRecording() {
        // Button turns teal filled
        btnMicContainer.setBackgroundResource(R.drawable.bg_circle_inner);
        ivMicIcon.setImageResource(R.drawable.ic_mic_white);

        // Label changes
        tvHoldLabel.setText("Merekam...");
        tvHoldLabel.setTextColor(ContextCompat.getColor(this, R.color.recording_red));

        // Show timer
        tvTimer.setVisibility(View.VISIBLE);
        tvTimer.setText("00:00");

        // Info text
        tvInfoText.setText("🔴  Lepaskan untuk review aspirasi");

        // Scale button down slightly
        btnMicContainer.animate().scaleX(0.92f).scaleY(0.92f).setDuration(150).start();

        // Stop idle breath animation
        if (ringBreathAnimSet != null) {
            ringBreathAnimSet.cancel();
        }
    }


    private void updateUIIdle() {
        btnMicContainer.setBackgroundResource(R.drawable.bg_circle_center);
        ivMicIcon.setImageResource(R.drawable.ic_mic_teal);
        btnMicContainer.animate().scaleX(1f).scaleY(1f).setDuration(150).start();

        tvHoldLabel.setText("Tahan untuk Bicara");
        tvHoldLabel.setTextColor(ContextCompat.getColor(this, R.color.text_dark));

        tvInfoText.setText("✨  Cukup bicara, AI kami yang akan bekerja.");
        tvTimer.setVisibility(View.GONE);

        startIdleBreathAnimation();
    }

    // ==================== ANIMATIONS ====================

    private void startIdleBreathAnimation() {
        // Subtle breathing animation on the rings
        ObjectAnimator outerScale = ObjectAnimator.ofFloat(ringOuter, "scaleX", 1f, 1.03f, 1f);
        ObjectAnimator outerScaleY = ObjectAnimator.ofFloat(ringOuter, "scaleY", 1f, 1.03f, 1f);
        outerScale.setDuration(3000);
        outerScaleY.setDuration(3000);
        outerScale.setRepeatCount(ValueAnimator.INFINITE);
        outerScaleY.setRepeatCount(ValueAnimator.INFINITE);

        ObjectAnimator middleScale = ObjectAnimator.ofFloat(ringMiddle, "scaleX", 1f, 1.02f, 1f);
        ObjectAnimator middleScaleY = ObjectAnimator.ofFloat(ringMiddle, "scaleY", 1f, 1.02f, 1f);
        middleScale.setDuration(2500);
        middleScaleY.setDuration(2500);
        middleScale.setRepeatCount(ValueAnimator.INFINITE);
        middleScaleY.setRepeatCount(ValueAnimator.INFINITE);
        middleScale.setStartDelay(300);
        middleScaleY.setStartDelay(300);

        ringBreathAnimSet = new AnimatorSet();
        ringBreathAnimSet.setInterpolator(new AccelerateDecelerateInterpolator());
        ringBreathAnimSet.playTogether(outerScale, outerScaleY, middleScale, middleScaleY);
        ringBreathAnimSet.start();
    }

    private void startPulseAnimation() {
        pulseRing.setAlpha(0f);
        pulseRing.setScaleX(0.8f);
        pulseRing.setScaleY(0.8f);

        ObjectAnimator alpha = ObjectAnimator.ofFloat(pulseRing, "alpha", 0f, 0.7f, 0f);
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(pulseRing, "scaleX", 0.85f, 1.15f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(pulseRing, "scaleY", 0.85f, 1.15f);

        alpha.setDuration(1200);
        scaleX.setDuration(1200);
        scaleY.setDuration(1200);
        alpha.setRepeatCount(ValueAnimator.INFINITE);
        scaleX.setRepeatCount(ValueAnimator.INFINITE);
        scaleY.setRepeatCount(ValueAnimator.INFINITE);

        pulseAnimSet = new AnimatorSet();
        pulseAnimSet.setInterpolator(new AccelerateDecelerateInterpolator());
        pulseAnimSet.playTogether(alpha, scaleX, scaleY);
        pulseAnimSet.start();
    }

    private void stopPulseAnimation() {
        if (pulseAnimSet != null) {
            pulseAnimSet.cancel();
        }
        pulseRing.animate().alpha(0f).scaleX(1f).scaleY(1f).setDuration(200).start();
    }

    // ==================== TIMER ====================

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            elapsedSeconds++;
            int min = elapsedSeconds / 60;
            int sec = elapsedSeconds % 60;
            tvTimer.setText(String.format(Locale.getDefault(), "%02d:%02d", min, sec));
            timerHandler.postDelayed(this, 1000);
        }
    };

    // ==================== LIFECYCLE ====================

    @Override
    protected void onStop() {
        super.onStop();
        if (isRecording) {
            stopRecordingAndNavigateToReview();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        timerHandler.removeCallbacksAndMessages(null);
        if (ringBreathAnimSet != null) ringBreathAnimSet.cancel();
        if (pulseAnimSet != null) pulseAnimSet.cancel();
        if (mediaRecorder != null) {
            mediaRecorder.release();
            mediaRecorder = null;
        }
    }
}
