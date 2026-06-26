package com.android.aspirabeta;

import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import android.util.Base64;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class ReviewActivity extends AppCompatActivity {

    private static final String TAG = "ReviewActivity";

    public static final String EXTRA_AUDIO_PATH = "AUDIO_PATH";
    public static final String EXTRA_DURATION = "DURATION_SECONDS";

    // API Key loaded from BuildConfig (set in local.properties)
    private static final String GEMINI_API_KEY = BuildConfig.GEMINI_API_KEY;

    // UI
    private FrameLayout btnPlayPause, btnSend;
    private ImageView ivPlayPauseIcon, ivSendIcon;
    private SeekBar seekBar;
    private TextView tvCurrentTime, tvTotalTime, tvUploadProgress, tvSendLabel;
    private TextView btnRerecord;

    // Audio
    private MediaPlayer mediaPlayer;
    private String audioPath;
    private int durationSeconds;
    private boolean isPlaying = false;

    // SeekBar updater
    private Handler seekHandler = new Handler(Looper.getMainLooper());

    // Firebase
    private FirebaseFirestore firestore;
    private FirebaseStorage storage;
    private boolean isUploading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_review);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootReview), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Get data from intent
        audioPath = getIntent().getStringExtra(EXTRA_AUDIO_PATH);
        durationSeconds = getIntent().getIntExtra(EXTRA_DURATION, 0);

        if (audioPath == null || !new File(audioPath).exists()) {
            Toast.makeText(this, "File rekaman tidak ditemukan", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Initialize Firebase
        firestore = FirebaseFirestore.getInstance();
        storage = FirebaseStorage.getInstance();

        initViews();
        setupMediaPlayer();
        setupListeners();
    }

    private void initViews() {
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnSend = findViewById(R.id.btnSend);
        ivPlayPauseIcon = findViewById(R.id.ivPlayPauseIcon);
        ivSendIcon = findViewById(R.id.ivSendIcon);
        seekBar = findViewById(R.id.seekBar);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        tvUploadProgress = findViewById(R.id.tvUploadProgress);
        tvSendLabel = findViewById(R.id.tvSendLabel);
        btnRerecord = findViewById(R.id.btnRerecord);
    }

    private void setupMediaPlayer() {
        try {
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(audioPath);
            mediaPlayer.prepare();

            int totalMs = mediaPlayer.getDuration();
            seekBar.setMax(totalMs);
            tvTotalTime.setText(formatTime(totalMs));

            // If we have duration from recording, use it; otherwise use MediaPlayer's
            if (durationSeconds <= 0) {
                durationSeconds = totalMs / 1000;
            }

            mediaPlayer.setOnCompletionListener(mp -> {
                isPlaying = false;
                ivPlayPauseIcon.setImageResource(R.drawable.ic_play_white);
                seekHandler.removeCallbacks(seekRunnable);
                seekBar.setProgress(0);
                tvCurrentTime.setText(formatTime(0));
            });

        } catch (IOException e) {
            Log.e(TAG, "MediaPlayer init failed", e);
            Toast.makeText(this, "Gagal membuka file audio", Toast.LENGTH_SHORT).show();
        }
    }

    private void setupListeners() {
        // Play / Pause
        btnPlayPause.setOnClickListener(v -> {
            if (mediaPlayer == null) return;

            if (isPlaying) {
                pausePlayback();
            } else {
                startPlayback();
            }
        });

        // Scale animation for play button
        btnPlayPause.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(100).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    break;
            }
            return false;
        });

        // SeekBar
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && mediaPlayer != null) {
                    mediaPlayer.seekTo(progress);
                    tvCurrentTime.setText(formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {}

            @Override
            public void onStopTrackingTouch(SeekBar sb) {}
        });

        // Send / KIRIM LAPORAN
        btnSend.setOnClickListener(v -> {
            if (!isUploading) {
                uploadToFirebase();
            }
        });

        // Scale animation for send button
        btnSend.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(100).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    break;
            }
            return false;
        });

        // Rekam Ulang
        btnRerecord.setOnClickListener(v -> {
            // Go back to recorder
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
            finish();
        });
    }

    // ==================== PLAYBACK ====================

    private void startPlayback() {
        if (mediaPlayer == null) return;
        mediaPlayer.start();
        isPlaying = true;
        ivPlayPauseIcon.setImageResource(R.drawable.ic_pause_white);
        seekHandler.post(seekRunnable);
    }

    private void pausePlayback() {
        if (mediaPlayer == null) return;
        mediaPlayer.pause();
        isPlaying = false;
        ivPlayPauseIcon.setImageResource(R.drawable.ic_play_white);
        seekHandler.removeCallbacks(seekRunnable);
    }

    private final Runnable seekRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null && isPlaying) {
                int pos = mediaPlayer.getCurrentPosition();
                seekBar.setProgress(pos);
                tvCurrentTime.setText(formatTime(pos));
                seekHandler.postDelayed(this, 200);
            }
        }
    };

    // ==================== FIREBASE UPLOAD ====================

    private void uploadToFirebase() {
        File audioFile = new File(audioPath);
        if (!audioFile.exists()) {
            showError("File rekaman tidak ditemukan");
            return;
        }

        // Stop playback if playing
        if (isPlaying) {
            pausePlayback();
        }

        isUploading = true;
        tvUploadProgress.setVisibility(View.VISIBLE);
        tvUploadProgress.setText("⏳  Memproses dan mengirim...");
        tvUploadProgress.setTextColor(ContextCompat.getColor(this, R.color.teal_600));
        tvSendLabel.setText("MENGIRIM...");

        String fileName = audioFile.getName();

        // Convert audio file to Base64 in background thread
        new Thread(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                FileInputStream fis = new FileInputStream(audioFile);
                byte[] buf = new byte[1024];
                int n;
                while (-1 != (n = fis.read(buf))) {
                    baos.write(buf, 0, n);
                }
                fis.close();
                
                byte[] audioBytes = baos.toByteArray();
                String base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP);
                
                // Construct data URI scheme for audio (ready to play in web browser)
                String audioDataUri = "data:audio/mp4;base64," + base64Audio;
                
                new Handler(Looper.getMainLooper()).post(() -> {
                    tvUploadProgress.setText("🤖  Menganalisis suara dengan AI...");
                    analyzeWithGemini(base64Audio, audioDataUri, fileName);
                });
                
            } catch (Exception e) {
                Log.e(TAG, "Base64 encoding failed", e);
                new Handler(Looper.getMainLooper()).post(() -> {
                    isUploading = false;
                    showError("Gagal memproses rekaman: " + e.getMessage());
                    tvSendLabel.setText("KIRIM LAPORAN");
                });
            }
        }).start();
    }

    private void analyzeWithGemini(String base64Audio, String audioDataUri, String fileName) {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .build();
        
        MediaType JSON = MediaType.get("application/json; charset=utf-8");
        
        try {
            JSONObject jsonBody = new JSONObject();
            JSONArray contents = new JSONArray();
            JSONObject contentObj = new JSONObject();
            JSONArray parts = new JSONArray();
            
            // Text prompt
            JSONObject textPart = new JSONObject();
            textPart.put("text", "Ekstrak informasi dari rekaman keluhan warga ini. Format wajib JSON murni tanpa markdown (jangan gunakan blok ```json): {\"nama\": \"nama pelapor\", \"subjek\": \"judul keluhan singkat\", \"kategori\": \"pilih salah satu: Infrastruktur & Fasilitas Umum, Layanan Masyarakat, Keamanan & Ketertiban, Kesehatan, Bantuan Sosial\", \"transkripsi\": \"seluruh teks ucapan\"}. Jika tidak ada nama sebut 'Warga Anonim'.");
            parts.put(textPart);
            
            // Audio inlineData
            JSONObject audioPart = new JSONObject();
            JSONObject inlineData = new JSONObject();
            inlineData.put("mimeType", "audio/mp4");
            inlineData.put("data", base64Audio);
            audioPart.put("inlineData", inlineData);
            parts.put(audioPart);
            
            contentObj.put("parts", parts);
            contents.put(contentObj);
            jsonBody.put("contents", contents);
            
            RequestBody body = RequestBody.create(jsonBody.toString(), JSON);
            Request request = new Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent?key=" + GEMINI_API_KEY.trim())
                    .post(body)
                    .build();
            
            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    new Handler(Looper.getMainLooper()).post(() -> {
                        isUploading = false;
                        showError("Gagal menghubungi AI: " + e.getMessage());
                        tvSendLabel.setText("KIRIM LAPORAN");
                    });
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    String resBody = response.body().string();
                    if (response.isSuccessful()) {
                        try {
                            JSONObject resJson = new JSONObject(resBody);
                            JSONArray candidates = resJson.getJSONArray("candidates");
                            JSONObject firstCandidate = candidates.getJSONObject(0);
                            JSONObject content = firstCandidate.getJSONObject("content");
                            JSONArray partsRes = content.getJSONArray("parts");
                            String aiText = partsRes.getJSONObject(0).getString("text");
                            
                            // Parse JSON from AI text
                            String cleanJsonStr = aiText.replace("```json", "").replace("```", "").trim();
                            JSONObject aiData = new JSONObject(cleanJsonStr);
                            
                            new Handler(Looper.getMainLooper()).post(() -> {
                                tvUploadProgress.setText("💾  Menyimpan ke database...");
                                saveToFirestore(audioDataUri, fileName, aiData);
                            });
                            
                        } catch (Exception e) {
                            Log.e(TAG, "Parsing AI JSON failed", e);
                            new Handler(Looper.getMainLooper()).post(() -> {
                                isUploading = false;
                                showError("AI mengembalikan format yang salah");
                                tvSendLabel.setText("KIRIM LAPORAN");
                            });
                        }
                    } else {
                        Log.e(TAG, "AI Error: " + resBody);
                        new Handler(Looper.getMainLooper()).post(() -> {
                            isUploading = false;
                            String errorMessage = "Error AI: " + response.code();
                            try {
                                JSONObject errObj = new JSONObject(resBody);
                                if (errObj.has("error")) {
                                    errorMessage = errObj.getJSONObject("error").getString("message");
                                }
                            } catch (Exception ignore) {}
                            showError(errorMessage);
                            tvSendLabel.setText("KIRIM LAPORAN");
                        });
                    }
                }
            });
            
        } catch (Exception e) {
             Log.e(TAG, "Request build failed", e);
        }
    }

    private void saveToFirestore(String audioUrl, String fileName, JSONObject aiData) {
        Map<String, Object> aspirasi = new HashMap<>();
        aspirasi.put("audioUrl", audioUrl);
        aspirasi.put("fileName", fileName);
        aspirasi.put("durationSeconds", durationSeconds);
        aspirasi.put("durationFormatted", String.format(Locale.getDefault(), "%02d:%02d",
                durationSeconds / 60, durationSeconds % 60));
        aspirasi.put("createdAt", FieldValue.serverTimestamp());
        aspirasi.put("status", "baru");
        
        try {
            // Data dari AI
            aspirasi.put("nama", aiData.optString("nama", "Anonim"));
            aspirasi.put("subjek", aiData.optString("subjek", "Tanpa Subjek"));
            aspirasi.put("kategori", aiData.optString("kategori", "Lainnya"));
            aspirasi.put("transkripsi", aiData.optString("transkripsi", ""));
            
            // Format waktu untuk tampilan
            aspirasi.put("waktu", "Hari ini, " + new java.text.SimpleDateFormat("HH:mm 'WIB'", Locale.getDefault()).format(new java.util.Date()));
        } catch (Exception e) {
            Log.e(TAG, "Error putting AI data", e);
        }

        firestore.collection("aspirasi")
                .add(aspirasi)
                .addOnSuccessListener(documentReference -> {
                    Log.d(TAG, "Saved to Firestore: " + documentReference.getId());
                    isUploading = false;
                    showSuccess();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Firestore save failed", e);
                    isUploading = false;
                    showError("Gagal menyimpan: " + e.getMessage());
                    tvSendLabel.setText("KIRIM LAPORAN");
                });
    }

    private void showSuccess() {
        tvUploadProgress.setText("✅  Aspirasi berhasil terkirim!");
        tvUploadProgress.setTextColor(ContextCompat.getColor(this, R.color.teal_600));
        tvUploadProgress.setAlpha(0f);
        tvUploadProgress.animate().alpha(1f).setDuration(400).start();
        tvSendLabel.setText("TERKIRIM ✓");

        Toast.makeText(this, "Aspirasi berhasil dikirim!", Toast.LENGTH_SHORT).show();

        // Return to recorder after delay
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Intent intent = new Intent(ReviewActivity.this, VoiceRecorderActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        }, 2000);
    }

    private void showError(String message) {
        tvUploadProgress.setText("❌  " + message);
        tvUploadProgress.setTextColor(ContextCompat.getColor(this, R.color.recording_red));
        tvUploadProgress.setVisibility(View.VISIBLE);
    }

    // ==================== UTILS ====================

    private String formatTime(int millis) {
        int totalSeconds = millis / 1000;
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }

    // ==================== LIFECYCLE ====================

    @Override
    protected void onPause() {
        super.onPause();
        if (isPlaying) {
            pausePlayback();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        seekHandler.removeCallbacksAndMessages(null);
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }
}
