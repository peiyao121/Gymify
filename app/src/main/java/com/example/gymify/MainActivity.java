package com.example.gymify;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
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
    private boolean isRecording = false; // Changed to false by default
    private String selectedExerciseName = "No exercise selected";

    private int currentImageWidth = 0;
    private int currentImageHeight = 0;

    // Track current camera lens
    private int lensFacing = CameraSelector.LENS_FACING_BACK;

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
        Button btnFlipCamera = findViewById(R.id.btnFlipCamera);

        // Handle System Bars
        ViewCompat.setOnApplyWindowInsetsListener(header, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), insets.top, v.getPaddingRight(), v.getPaddingBottom());
            return windowInsets;
        });

        recorder = PoseRecorder.getInstance();
        repCounter = new SimpleRepCounter();

        initTTS();

        // 2. Exercise Selection
        String[] exercises = {
                "Lat Pulldown",
                "Bicep Curls (not currently supported)",
                "Shoulder Press (not currently supported)"
        };

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.select_dialog_item, exercises) {
            @Override
            public boolean isEnabled(int position) {
                return position == 0; // Only Lat Pulldown is enabled
            }

            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                TextView tv = (TextView) view.findViewById(android.R.id.text1);
                if (position > 0) {
                    tv.setTextColor(Color.GRAY);
                } else {
                    tv.setTextColor(Color.BLACK);
                }
                return view;
            }
        };

        btnSelectExercise.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Select Exercise")
                    .setAdapter(adapter, (dialog, which) -> {
                        selectedExerciseName = "Lat Pulldown";
                        tvCurrentExercise.setText("Current: " + selectedExerciseName);
                        
                        // FIX: Clear old data when selecting a new session
                        recorder.clear();
                        repCounter.reset();
                        
                        isRecording = true; // Start recognition only after selection
                        tvDebug.setText("New session started. Ready!");
                    })
                    .show();
        });

        // 3. Reset Logic
        btnRestart.setOnClickListener(v -> {
            if (tts != null && tts.isSpeaking()) tts.stop();
            repCounter.reset();
            recorder.clear();
            isRecording = false; // Stop recognition on reset
            selectedExerciseName = "No exercise selected";
            tvCurrentExercise.setText(selectedExerciseName);
            runOnUiThread(() -> {
                tvDebug.setText("Data reset. Please select an exercise.");
                Toast.makeText(this, "Reset Successful", Toast.LENGTH_SHORT).show();
            });
        });

        // Flip Camera Logic
        btnFlipCamera.setOnClickListener(v -> {
            lensFacing = (lensFacing == CameraSelector.LENS_FACING_BACK) 
                         ? CameraSelector.LENS_FACING_FRONT 
                         : CameraSelector.LENS_FACING_BACK;
            startCamera(); // Restart camera with new lens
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
            if (status == TextToSpeech.SUCCESS) tts.setLanguage(Locale.US);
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
                    
                    // Only process AI if an exercise is selected and we are recording
                    if (!isRecording) {
                        if (graphicOverlay != null) graphicOverlay.updatePose(null); // Clear overlay
                        imageProxy.close();
                        return;
                    }

                    if (graphicOverlay != null) graphicOverlay.setImageSourceInfo(currentImageWidth, currentImageHeight);
                    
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

                CameraSelector cameraSelector = new CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
                        .build();
                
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
        // Check if we actually recorded anything before showing the dialog
        if (recorder.getSummaryFeatures().isEmpty()) {
            Toast.makeText(this, "No workout data captured yet!", Toast.LENGTH_SHORT).show();
            return;
        }

        isRecording = false;
        new AlertDialog.Builder(this)
                .setTitle("Workout Finished")
                .setMessage("Data collection complete. Analyze and hear your feedback?")
                .setPositiveButton("Analyze", (dialog, which) -> requestAiFeedback(selectedExerciseName))
                .setNegativeButton("Cancel", (dialog, which) -> isRecording = true)
                .setCancelable(false)
                .show();
    }

    private void requestAiFeedback(String exerciseName) {
        tvDebug.setText("AI Coach is formulating your feedback...");
        List<String> summary = recorder.getSummaryFeatures();
        
        // Balanced Prompt: Strict but Encouraging
        String myPrompt = "Role: You are a professional and firm fitness coach who balances discipline with encouragement. \n" +
                "Instruction: Critically analyze the workout data for " + exerciseName + ". \n" +
                "Constraint: Be direct and technical. Do NOT use raw numbers. Focus on identifying flaws while acknowledging effort. \n" +
                "Goal: Provide a balanced critique. First, acknowledge the completion of the set with a brief encouraging remark. Second, point out technical weaknesses or incomplete ranges of motion. Third, provide specific, mandatory corrections. \n" +
                "Tone: Authoritative yet motivating. Do not be overly harsh or insulting, but do not compromise on standards. \n" +
                "Time Constraint: The entire response must be readable within one minute. \n\n" +
                "Workout Statistics: " + summary.toString();

        AIFeedbackService.postPrompt(myPrompt, new AIFeedbackService.FeedbackCallback() {
            @Override
            public void onSuccess(String feedback) {
                runOnUiThread(() -> {
                    tvDebug.setText("Coach Feedback:\n" + feedback);
                    speak(feedback);
                    recorder.clear(); // Clear after successful feedback
                });
            }
            @Override
            public void onFailure(String error) {
                runOnUiThread(() -> {
                    tvDebug.setText("AI Error: " + error);
                    isRecording = true; // Resume recording if AI fails
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (recorder != null) recorder.clear();
        if (repCounter != null) repCounter.reset();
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
