package com.example.gymify;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseDetection;
import com.google.mlkit.vision.pose.PoseDetector;
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@ExperimentalGetImage
public class MainActivity extends AppCompatActivity {

    private PreviewView viewFinder;
    private GraphicOverlay graphicOverlay;
    private TextView tvDebug;
    private TextView tvCurrentExercise;
    private TextToSpeech tts;
    
    private ExecutorService cameraExecutor;
    private PoseDetector poseDetector;

    private SimpleRepCounter repCounter;
    private PoseRecorder recorder;
    private boolean isRecording = true;
    private String selectedExerciseName = "No exercise selected";

    private int currentImageWidth = 0;
    private int currentImageHeight = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 1. Bind UI Components
        viewFinder = findViewById(R.id.viewFinder);
        graphicOverlay = findViewById(R.id.graphicOverlay);
        tvDebug = findViewById(R.id.tvDebug);
        tvCurrentExercise = findViewById(R.id.tvCurrentExercise);
        
        LinearLayout header = findViewById(R.id.header);
        Button btnFinish = findViewById(R.id.btnFinish);
        Button btnSelectExercise = findViewById(R.id.btnSelectExercise);
        Button btnRestart = findViewById(R.id.btnRestart); 

        // --- NEW: Handle System Bars (Status Bar & Navigation Bar) for full-screen display ---
        ViewCompat.setOnApplyWindowInsetsListener(header, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            // Apply the status bar height as top padding to prevent UI from overlapping
            v.setPadding(v.getPaddingLeft(), insets.top, v.getPaddingRight(), v.getPaddingBottom());
            return windowInsets;
        });

        recorder = PoseRecorder.getInstance();
        repCounter = new SimpleRepCounter();

        initTTS();

        // 2. Exercise Selection Logic
        String[] exercises = {"Lat Pulldown", "Bicep Curls", "Shoulder Press"};
        btnSelectExercise.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Select Exercise")
                    .setItems(exercises, (dialog, which) -> {
                        selectedExerciseName = exercises[which];
                        tvCurrentExercise.setText("Current: " + selectedExerciseName);
                        isRecording = true;
                    })
                    .show();
        });

        // 3. Reset Logic (Restart)
        btnRestart.setOnClickListener(v -> {
            if (tts != null && tts.isSpeaking()) {
                tts.stop();
            }
            repCounter.reset();
            recorder.clear();
            isRecording = true;
            runOnUiThread(() -> {
                tvDebug.setText("Data reset. Please start exercise.");
                Toast.makeText(this, "Reset Successful", Toast.LENGTH_SHORT).show();
            });
        });

        // 4. Listen for Keyframes
        repCounter.setOnKeyFrameListener((peak, peakTime, trough, troughTime, count) -> {
            if (!isRecording) return;
            recorder.record(new FrameData(peakTime, peak, currentImageWidth, currentImageHeight));
            recorder.record(new FrameData(troughTime, trough, currentImageWidth, currentImageHeight));
            runOnUiThread(() -> tvDebug.setText("Exercise: " + selectedExerciseName + "\nCount: " + count));
        });

        btnFinish.setOnClickListener(v -> finishWorkout());

        // 5. Initialize Camera & AI
        PoseDetectorOptions options = new PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                .build();
        poseDetector = PoseDetection.getClient(options);
        cameraExecutor = Executors.newSingleThreadExecutor();

        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, 10);
        }
    }

    private void initTTS() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
            }
        });
    }

    private String cleanTextForSpeech(String text) {
        if (text == null) return "";
        return text.replaceAll("[\\*#_\\-]", "").replaceAll("\\s+", " ").trim();
    }

    private void speak(String text) {
        if (tts != null) {
            String cleanText = cleanTextForSpeech(text);
            tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, "GymAI_Feedback");
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    currentImageWidth = imageProxy.getWidth();
                    currentImageHeight = imageProxy.getHeight();
                    if (graphicOverlay != null) {
                        graphicOverlay.setImageSourceInfo(currentImageWidth, currentImageHeight);
                    }
                    android.media.Image mediaImage = imageProxy.getImage();
                    if (mediaImage != null) {
                        long frameTimestamp = System.currentTimeMillis();
                        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
                        poseDetector.process(image)
                                .addOnSuccessListener(pose -> processPose(pose, frameTimestamp))
                                .addOnFailureListener(e -> Log.e("GymAI", "AI Error", e))
                                .addOnCompleteListener(task -> imageProxy.close());
                    } else {
                        imageProxy.close();
                    }
                });

                CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);
            } catch (ExecutionException | InterruptedException e) {
                Log.e("GymAI", "Camera start failed", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void processPose(Pose pose, long timestamp) {
        if (pose == null || pose.getAllPoseLandmarks().isEmpty()) return;
        runOnUiThread(() -> { if (graphicOverlay != null) graphicOverlay.updatePose(pose); });
        repCounter.processPose(pose, timestamp);
    }

    private void finishWorkout() {
        isRecording = false;
        new AlertDialog.Builder(this)
                .setTitle("Workout Finished")
                .setMessage("Current Exercise: " + selectedExerciseName + "\nData collection complete. Analyze and read feedback?")
                .setPositiveButton("Analyze", (dialog, which) -> requestAiFeedback(selectedExerciseName))
                .setCancelable(false)
                .show();
    }

    private void requestAiFeedback(String exerciseName) {
        tvDebug.setText("AI Coach is analyzing and preparing to read...");
        List<String> summary = recorder.getSummaryFeatures();
        String myPrompt = "You are a professional fitness coach. Please give concise advice based on the following data, speak the main points directly.\n" +
                "Exercise: " + exerciseName + "\n" +
                "Data: " + summary.toString() + "\n" +
                "Please respond in English, limit the word count to under 50 words for easy reading.";

        AIFeedbackService.postPrompt(myPrompt, new AIFeedbackService.FeedbackCallback() {
            @Override
            public void onSuccess(String feedback) {
                runOnUiThread(() -> {
                    tvDebug.setText("AI Coach Feedback:\n" + feedback);
                    speak(feedback);
                    recorder.clear();
                });
            }
            @Override
            public void onFailure(String error) {
                runOnUiThread(() -> tvDebug.setText("AI Error: " + error));
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }

    private boolean allPermissionsGranted() {
        return ContextCompat.checkSelfPermission(getBaseContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 10 && allPermissionsGranted()) startCamera();
    }
}